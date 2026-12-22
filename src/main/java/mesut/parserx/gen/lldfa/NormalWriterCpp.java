package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.FirstSet;
import mesut.parserx.nodes.*;

import java.util.Set;

//writes c++ code for a grammar node
public class NormalWriterCpp extends BaseVisitor<Void, Void> {
    CodeWriter w;
    Tree tree;
    int index = 0;
    Node prev;
    RuleDecl curRule;

    public NormalWriterCpp(CodeWriter w, Tree tree) {
        this.w = w;
        this.tree = tree;
    }

    String loopExpr(Set<Name> set) {
        var sb = new StringBuilder();
        for (var it = set.iterator(); it.hasNext(); ) {
            var tok = it.next();
            sb.append(String.format("ts.la->type == Tokens::%s", tok.name.equals("$") ? "EOF_" : tok.name));
            if (it.hasNext()) {
                sb.append(" || ");
            }
        }
        return sb.toString();
    }

    //alternative that consumes nothing
    boolean isEpsilonAlt(Node node) {
        return FirstSet.tokens(node, tree).isEmpty() && FirstSet.canBeEmpty(node, tree);
    }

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
            w.append("%sif(%s){", first ? "" : "else ", loopExpr(FirstSet.tokens(ch, tree)));
            ch.accept(this, arg);
            w.append("}");
            first = false;
        }
        if (!terminated) {
            w.append("else throw std::runtime_error(\"expecting one of %s got: \" + ts.la->toString());", FirstSet.tokens(or, tree));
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
        if (factored.astInfo.isInLoop) {
            w.append("%s->%s.push_back(%s);", outer, factored.astInfo.varName, factored.name);
        } else {
            w.append("%s->%s = %s;", outer, factored.astInfo.varName, factored.name);
        }
        return null;
    }

    @Override
    public Void visitRegex(Regex regex, Void arg) {
        var ch = regex.node;
        var la = loopExpr(FirstSet.tokens(ch, tree));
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
        String outer = name.astInfo.outerVar;
        String rhs;
        if (name.isToken) {
            rhs = String.format("ts.consume(Tokens::%s, \"%s\")", name.name, name.name);
        } else {
            rhs = name.name + "()";
        }
        if (name.astInfo.isInLoop) {
            w.append("%s->%s.push_back(%s);", outer, name.astInfo.varName, rhs);
        } else {
            w.append("%s->%s = %s;", outer, name.astInfo.varName, rhs);
        }
        if (name.action != null) {
            w.append(trimAction(name.action));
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
                w.append("%s* tmp = %s(%s);", type.cpp(), name.name, arg);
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
        var type = seq.astInfo.altType.cpp();
        w.append("%s* %s = new %s();", type, seq.astInfo.varName, type);
        w.append("%s->holder = res;", seq.astInfo.varName);
        w.append("res->%s = %s;", seq.astInfo.varName, seq.astInfo.varName);
        w.append("res->which = %s;", seq.astInfo.which.get());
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
}
