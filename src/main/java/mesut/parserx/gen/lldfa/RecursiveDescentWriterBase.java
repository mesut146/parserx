package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.AstType;
import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.FirstSet;
import mesut.parserx.nodes.*;

import mesut.parserx.gen.transform.GreedyNormalizer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

//shared recursive descent parser writer, language-specific parts are in hooks
public abstract class RecursiveDescentWriterBase extends BaseVisitor<Void, Void> {
    CodeWriter w;
    Tree tree;
    int index = 0;
    int nodeCounter = 0;
    int greedyCounter = 0;
    Node prev;
    RuleDecl curRule;
    LlKLookahead llk;

    protected RecursiveDescentWriterBase(CodeWriter w, Tree tree) {
        this(w, tree, null);
    }

    protected RecursiveDescentWriterBase(CodeWriter w, Tree tree, LlKLookahead llk) {
        this.w = w;
        this.tree = tree;
        this.llk = llk;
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

    protected abstract String tokenIdExpr(Name token);

    protected abstract String lookaheadTypeExpr(int offset);

    protected abstract String typeName(AstType type);

    protected abstract String typeRef(AstType type);

    protected abstract String intListEmptyExpr(String list);

    protected abstract void writeIntListDecl(String name);

    protected abstract void writeIntListAdd(String list, String expr);

    protected abstract void writeIntListPop(String list, String varName);

    protected abstract void writeScalarSnapshot(String var, AstType type, String expr);

    protected abstract void writeScalarRestore(String expr, String var);

    protected abstract void writeListSizeSnapshot(String var, String expr);

    protected abstract void writeListRestore(String var, String expr);

    protected abstract void writeCatch(int gid);

    protected abstract void writeIterationCatch(int gid);

    protected abstract void writeRethrow(int gid);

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
        var rhs = name.isToken ? tokenCall(name) : ruleCall(name);
        if (name.astInfo.isLocal) {
            w.append("%s %s = %s;", typeRef(astTypeFor(name)), name.astInfo.varName, rhs);
        } else {
            var lhs = member(name.astInfo.outerVar, name.astInfo.varName);
            writeValue(lhs, rhs, name.isToken, astTypeFor(name), name.astInfo.isInLoop, name.astInfo.outerVar);
        }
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
        writeSeqNodes(seq, 0, outerExpr(seq));
        return null;
    }

    String outerExpr(Sequence seq) {
        if (seq.astInfo.varName != null) {
            return seq.astInfo.varName;
        }
        for (var ch : seq) {
            var outer = findOuter(ch);
            if (outer != null) return outer;
        }
        return "res";
    }

    String findOuter(Node node) {
        if (node.astInfo.outerVar != null) return node.astInfo.outerVar;
        if (node.isSequence()) {
            for (var ch : node.asSequence()) {
                var res = findOuter(ch);
                if (res != null) return res;
            }
        } else if (node.isOr()) {
            for (var ch : node.asOr()) {
                var res = findOuter(ch);
                if (res != null) return res;
            }
        } else if (node.isGroup()) {
            return findOuter(node.asGroup().node);
        } else if (node.isRegex()) {
            return findOuter(node.asRegex().node);
        }
        return null;
    }

    void writeSeqNodes(Sequence seq, int start, String outer) {
        for (int i = start; i < seq.size(); i++) {
            var ch = seq.get(i);
            if (i < seq.size() - 1 && isGreedyLoop(ch, seq.get(i + 1))) {
                if (!tryWriteLlKLoop(seq, i, outer)) {
                    writeGreedyLoop(seq, i, outer);
                }
                index++;
                prev = ch;
                return;
            }
            ch.accept(this, null);
            index++;
            prev = ch;
        }
    }

    boolean isGreedyLoop(Node loop, Node next) {
        if (!(loop.isStar() || loop.isPlus())) return false;
        return GreedyNormalizer.hasGreedyTail(loop.copy(), FirstSet.firstSet(next, tree), tree) != null;
    }

    //condition matching any token sequence in the set using token-stream lookahead
    public String matchSequences(Set<LlKLookahead.Seq> seqs) {
        var sb = new StringBuilder();
        boolean first = true;
        for (var seq : seqs) {
            if (!first) sb.append(" || ");
            first = false;
            sb.append("(");
            for (int i = 0; i < seq.length(); i++) {
                if (i > 0) sb.append(" && ");
                sb.append(lookaheadTypeExpr(i)).append(" == ").append(tokenIdExpr(seq.token(i)));
            }
            sb.append(")");
        }
        return sb.toString();
    }

    //use bounded LL(k) lookahead for a direct greedy loop when continuation and
    //exit lookahead sets are disjoint. returns false to keep runtime rollback.
    boolean tryWriteLlKLoop(Sequence seq, int loopIndex, String outer) {
        if (llk == null || !llk.usable() || curRule == null) return false;
        var regex = seq.get(loopIndex).asRegex();
        var body = regex.node;
        var rest = new ArrayList<Node>(seq.list.subList(loopIndex + 1, seq.size()));
        var choice = llk.loopChoice(curRule.ref, body, rest);
        if (choice == null) return false;
        var cond = matchSequences(choice.cont);
        if (regex.isPlus()) {
            writeLoopBody(body);
            w.append("while (%s) {", cond);
            writeLoopBody(body);
            w.append("}");
        } else {
            w.append("while (%s) {", cond);
            writeLoopBody(body);
            w.append("}");
        }
        writeSeqNodes(seq, loopIndex + 1, outer);
        return true;
    }

    static class FieldSnap {
        String varName;
        AstType type;
        boolean list;
    }

    void collectSuffixFields(Node node, Map<String, FieldSnap> res) {
        if (node.isName() || node instanceof Factored) {
            if (node.astInfo.isInLoop) return;
            addField(res, node.astInfo.varName, fieldType(node), false);
        } else if (node.isRegex()) {
            var regex = node.asRegex();
            Node ch = regex.node;
            if (regex.isOptional()) {
                collectScalar(ch, res);
            } else {
                var varName = ch.astInfo.varName != null ? ch.astInfo.varName : regex.astInfo.varName;
                addField(res, varName, ch.astInfo.nodeType, true);
            }
        } else if (node.isSequence()) {
            for (var ch : node.asSequence()) collectSuffixFields(ch, res);
        } else if (node.isOr()) {
            for (var ch : node.asOr()) collectSuffixFields(ch, res);
        } else if (node.isGroup()) {
            collectSuffixFields(node.asGroup().node, res);
        }
    }

    void collectScalar(Node node, Map<String, FieldSnap> res) {
        if (node.isName() || node instanceof Factored) {
            addField(res, node.astInfo.varName, fieldType(node), false);
        } else if (node.isRegex()) {
            collectScalar(node.asRegex().node, res);
        } else if (node.isGroup()) {
            collectScalar(node.asGroup().node, res);
        } else if (node.isSequence()) {
            for (var ch : node.asSequence()) collectScalar(ch, res);
        } else if (node.isOr()) {
            for (var ch : node.asOr()) collectScalar(ch, res);
        }
    }

    //fully qualified type for snapshot declaration
    AstType fieldType(Node node) {
        if (node.isName()) {
            return astTypeFor(node.asName());
        }
        if (node instanceof Factored) {
            return astTypeFor(((Factored) node).original);
        }
        return node.astInfo.nodeType;
    }

    void addField(Map<String, FieldSnap> res, String varName, AstType type, boolean list) {
        if (varName == null) return;
        if (res.containsKey(varName)) return;
        var snap = new FieldSnap();
        snap.varName = varName;
        snap.type = type;
        snap.list = list;
        res.put(varName, snap);
    }

    void writeGreedyLoop(Sequence seq, int loopIndex, String outer) {
        int gid = ++greedyCounter;
        var loop = seq.get(loopIndex);
        var regex = loop.asRegex();
        var body = regex.node;
        var cond = loopCondition(FirstSet.tokens(body, tree));
        var marks = "greedyMarks" + gid;
        var sizes = "greedySizes" + gid;
        var loopVar = body.astInfo.varName != null ? body.astInfo.varName : loop.astInfo.varName;
        var loopExpr = member(outer, loopVar);
        var loopSize = loopExpr + ".size()";

        writeIntListDecl(marks);
        writeIntListDecl(sizes);
        if (regex.isPlus()) {
            //plus requires the first iteration to succeed
            w.append("int greedyFirstMark%d = ts.mark();", gid);
            w.append("int greedyFirstSize%d = %s;", gid, loopSize);
            writeLoopBody(body);
            writeIntListAdd(marks, "greedyFirstMark" + gid);
            writeIntListAdd(sizes, "greedyFirstSize" + gid);
        }
        w.append("while (%s) {", cond);
        w.append("int greedyIterMark%d = ts.mark();", gid);
        w.append("int greedyIterSize%d = %s;", gid, loopSize);
        w.append("try {");
        writeLoopBody(body);
        writeIntListAdd(marks, "greedyIterMark" + gid);
        writeIntListAdd(sizes, "greedyIterSize" + gid);
        w.down();
        writeIterationCatch(gid);
        w.append("ts.reset(greedyIterMark%d);", gid);
        writeListRestore("greedyIterSize" + gid, loopExpr);
        w.append("break;");
        w.append("}");
        w.append("}");

        var snapshots = new LinkedHashMap<String, FieldSnap>();
        for (int k = loopIndex + 1; k < seq.size(); k++) {
            collectSuffixFields(seq.get(k), snapshots);
        }
        var suffixMark = "greedySuffixMark" + gid;
        w.append("while (true) {");
        var idx = 0;
        for (var snap : snapshots.values()) {
            var expr = member(outer, snap.varName);
            var varName = "greedySnap" + gid + "_" + idx++;
            if (snap.list) {
                writeListSizeSnapshot(varName, expr);
            } else {
                writeScalarSnapshot(varName, snap.type, expr);
            }
        }
        w.append("int %s = ts.mark();", suffixMark);
        w.append("try {");
        writeSeqNodes(seq, loopIndex + 1, outer);
        w.append("break;");
        w.down();
        writeCatch(gid);
        w.append("ts.reset(%s);", suffixMark);
        idx = 0;
        for (var snap : snapshots.values()) {
            var expr = member(outer, snap.varName);
            var varName = "greedySnap" + gid + "_" + idx++;
            if (snap.list) {
                writeListRestore(varName, expr);
            } else {
                writeScalarRestore(expr, varName);
            }
        }
        if (regex.isStar()) {
            w.append("if (%s) {", intListEmptyExpr(marks));
        } else {
            w.append("if (%s.size() <= 1) {", marks);
        }
        writeRethrow(gid);
        w.append("}");
        var before = "greedyBefore" + gid;
        var sizeBefore = "greedySize" + gid;
        writeIntListPop(marks, before);
        writeIntListPop(sizes, sizeBefore);
        w.append("ts.reset(%s);", before);
        writeListRestore(sizeBefore, loopExpr);
        w.append("}"); //catch
        w.append("}"); //while true
    }

    void writeLoopBody(Node body) {
        body.accept(this, null);
    }

    static String joinArgs(Name name) {
        return name.args2.stream().map(param -> param.name).collect(Collectors.joining(", "));
    }
}
