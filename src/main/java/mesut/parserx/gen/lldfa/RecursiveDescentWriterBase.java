package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.AstType;
import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.FirstSet;
import mesut.parserx.nodes.*;

import java.util.Set;
import java.util.stream.Collectors;

//shared recursive descent parser writer, language-specific parts are in hooks
public abstract class RecursiveDescentWriterBase extends BaseVisitor<Void, Void> {
    CodeWriter w;
    Tree tree;
    int index = 0;
    int nodeCounter = 0;
    Node prev;
    RuleDecl curRule;

    protected RecursiveDescentWriterBase(CodeWriter w, Tree tree) {
        this.w = w;
        this.tree = tree;
    }

    //alternative that consumes nothing
    boolean isEpsilonAlt(Node node) {
        return FirstSet.tokens(node, tree).isEmpty() && FirstSet.canBeEmpty(node, tree);
    }

    protected abstract String loopCondition(Set<Name> set);

    protected abstract void writeError(Or or);

    protected abstract String member(String obj, String field);

    protected abstract void assign(String target, String rhs);

    protected abstract void addToList(String target, String rhs);

    protected abstract void setParent(String child, String parent);

    protected abstract String tokenCall(Name name);

    protected abstract String ruleCall(Name name);

    protected abstract String typeName(AstType type);

    protected abstract String typeRef(AstType type);

    @Override
    public Void visitOr(Or or, Void arg) {
        boolean first = true;
        boolean terminated = false;
        for (var ch : or) {
            if (isEpsilonAlt(ch)) {
                if (first) {
                    //epsilon matches anything, rest is unreachable
                    ch.accept(this, arg);
                } else {
                    w.append("else {");
                    ch.accept(this, arg);
                    w.append("}");
                }
                terminated = true;
                break;
            }
            w.append("%sif(%s){", first ? "" : "else ", loopCondition(FirstSet.tokens(ch, tree)));
            ch.accept(this, arg);
            w.append("}");
            first = false;
        }
        if (!terminated) {
            writeError(or);
        }
        return null;
    }

    @Override
    public Void visitName(Name name, Void arg) {
        consumer(name);
        return null;
    }

    @Override
    public Void visitFactored(Factored factored, Void arg) {
        var outer = factored.astInfo.outerVar;
        var target = member(outer, factored.astInfo.varName);
        writeValue(target, factored.name, factored.original.isToken, astTypeFor(factored.original),
                factored.astInfo.isInLoop, outer);
        return null;
    }

    //fully qualified ast type for local declarations
    AstType astTypeFor(Name name) {
        if (!name.isToken) {
            var decl = tree.getRule(name);
            if (decl != null && decl.retType != null) {
                return decl.retType;
            }
        }
        return name.astInfo.nodeType;
    }

    @Override
    public Void visitRegex(Regex regex, Void arg) {
        var ch = regex.node;
        var la = loopCondition(FirstSet.tokens(ch, tree));
        if (regex.isOptional()) {
            w.append("if(%s){", la);
            ch.accept(this, null);
            w.append("}");
        } else if (regex.isStar()) {
            w.append("while(%s){", la);
            ch.accept(this, null);
            w.append("}");
        } else {
            w.append("do{");
            ch.accept(this, null);
            w.down();
            w.append("}while(%s);", la);
        }
        return null;
    }

    private void consumer(Name name) {
        if (curRule.recInfo != null && (curRule.recInfo.isState || curRule.recInfo.isRec)) {
            recConsumer(name);
            return;
        }
        var lhs = member(name.astInfo.outerVar, name.astInfo.varName);
        var rhs = name.isToken ? tokenCall(name) : ruleCall(name);
        writeValue(lhs, rhs, name.isToken, astTypeFor(name), name.astInfo.isInLoop, name.astInfo.outerVar);
        if (name.action != null) {
            w.append(trimAction(name.action));
        }
    }

    //assign a parsed value and link generated ast nodes to their parent
    void writeValue(String target, String rhs, boolean isToken, AstType nodeType, boolean isLoop, String parent) {
        if (isToken) {
            if (isLoop) {
                addToList(target, rhs);
            } else {
                assign(target, rhs);
            }
            return;
        }
        if (isLoop) {
            var tmp = "parentNode" + (++nodeCounter);
            w.append("%s %s = %s;", typeRef(nodeType), tmp, rhs);
            setParent(tmp, parent);
            addToList(target, tmp);
        } else {
            assign(target, rhs);
            setParent(target, parent);
        }
    }

    String trimAction(String act) {
        return act.substring(2, act.length() - 2);
    }

    private void recConsumer(Name name) {
        if (index == 0) {
            var arg = "";
            if (!name.args2.isEmpty()) {
                arg = name.args2.get(0).name;
            }
            if (name.astInfo.isPrimary) {
                w.append("res = %s(%s);", name.name, arg);
            } else {
                var type = tree.getRule(name).retType;
                w.append("%s tmp = %s(%s);", typeRef(type), name.name, arg);
            }
        } else {
            if (prev.astInfo.isPrimary) {
                w.append("res = %s(res);", name.name);
            } else {
                w.append("res = %s(tmp);", name.name);
            }
        }
    }

    void createAlt(Node seq) {
        if (seq.astInfo.altType == null) return;
        var type = seq.astInfo.altType;
        var varName = seq.astInfo.varName;
        w.append("%s %s = new %s();", typeRef(type), varName, typeName(type));
        w.append("%s = res;", member(varName, "holder"));
        w.append("%s = %s;", member("res", varName), varName);
        setParent(varName, "res");
        w.append("%s = %s;", member("res", "which"), seq.astInfo.which.get());
    }

    //write one alternative of a switch case
    public void writeAlt(Node node) {
        if (!node.isSequence()) {
            //sequence creates its alt in visitSequence
            createAlt(node);
        }
        node.accept(this, null);
    }

    @Override
    public Void visitSequence(Sequence seq, Void arg) {
        index = 0;
        createAlt(seq);
        prev = null;
        for (Node ch : seq) {
            ch.accept(this, arg);
            index++;
            prev = ch;
        }
        return null;
    }

    static String joinArgs(Name name) {
        return name.args2.stream().map(param -> param.name).collect(Collectors.joining(", "));
    }
}
