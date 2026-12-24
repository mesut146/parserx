package mesut.parserx.gen.rdp;

import mesut.parserx.gen.AstInfo;
import mesut.parserx.gen.AstType;
import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.FirstSet;
import mesut.parserx.nodes.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

//writes an ordered-choice backtracking recursive descent parser.
//decisions are made at runtime: alternatives are tried in source order and
//failed attempts restore token stream and AST state.
public abstract class RdpWriterBase extends BaseVisitor<Void, Void> {
    CodeWriter w;
    Tree tree;
    RuleDecl curRule;
    int index = 0;
    Node prev;
    int nodeCounter = 0;
    int tempCounter = 0;
    Boolean hasActions;
    RdpFollowSet followSet;
    RdpFollowTable followTable;

    protected RdpWriterBase(CodeWriter w, Tree tree, RdpFollowSet followSet, RdpFollowTable followTable) {
        this.w = w;
        this.tree = tree;
        this.followSet = followSet;
        this.followTable = followTable;
    }

    //syntax hooks
    protected abstract String failType();

    protected abstract String tokenMatch(java.util.Set<Name> tokens);

    protected abstract String boolType();

    protected abstract String markExpr();

    protected abstract void resetCall(String markVar);

    protected abstract void throwFailure(String msg);

    protected abstract void beginTry();

    protected abstract void catchFailure(String varName);

    protected abstract void endCatch();

    protected abstract String member(String obj, String field);

    protected abstract void assign(String target, String rhs);

    protected abstract void addToList(String target, String rhs);

    protected abstract void setParent(String child, String parent);

    protected abstract String tokenCall(Name name);

    protected abstract String ruleCall(Name name, String followArg);

    protected abstract String followExpr(RdpFollowTable.Entry entry, boolean inherit);

    protected abstract String followHasExpr();

    protected abstract String typeName(AstType type);

    protected abstract String typeRef(AstType type);

    protected abstract String objectType();

    protected abstract String objectNull();

    protected abstract String castObject(String typeRef, String expr);

    protected abstract String nullLiteral();

    protected abstract String listSizeExpr(String expr);

    protected abstract void listTruncate(String expr, String sizeVar);

    protected abstract void intListDecl(String name);

    protected abstract void intListAdd(String list, String expr);

    protected abstract void intListPop(String list, String varName);

    protected abstract String intListEmptyExpr(String list);

    protected abstract void scalarNull(String target);

    protected abstract void rethrowFailure(String var);

    boolean isRecControl() {
        return curRule.recInfo != null && (curRule.recInfo.isState || curRule.recInfo.isRec);
    }

    String callRule(String name, String args, String followArg) {
        var sb = new StringBuilder(name).append("(");
        if (args != null && !args.isEmpty()) {
            sb.append(args).append(", ");
        }
        sb.append(followArg).append(")");
        return sb.toString();
    }

    String followArg(Node node) {
        var ctx = followSet.context(node);
        if (ctx == null) return "followCtx";
        return followExpr(followTable.get(ctx.direct), ctx.inherit);
    }

    String followCondition(Node node) {
        var ctx = followSet.context(node);
        if (ctx == null) return followHasExpr();
        String direct = ctx.direct.isEmpty() ? null : tokenMatch(ctx.direct);
        String inherited = ctx.inherit ? followHasExpr() : null;
        if (direct == null) return inherited;
        if (inherited == null) return direct;
        return "(" + direct + ") || (" + inherited + ")";
    }

    public void writeRuleBody(RuleDecl decl) {
        curRule = decl;
        index = 0;
        prev = null;
        if (decl.rhs.isOr()) {
            writeOr(decl.rhs.asOr(), "res");
            return;
        }
        parseRuleNode(decl.rhs, "res");
    }

    void parseRuleNode(Node node, String outer) {
        if (node.isSequence()) {
            var seq = node.asSequence();
            if (seq.astInfo.altType != null) {
                writeAltSequence(seq, outer);
            } else {
                writeSeqFrom(seq.list, 0, outer);
            }
        } else if (node.isOr()) {
            writeOr(node.asOr(), outer);
        } else if (node.isRegex()) {
            var list = new ArrayList<Node>();
            list.add(node);
            writeSeqFrom(list, 0, outer);
        } else {
            parseNode(node, outer);
        }
    }

    //a sequence carrying alt info (e.g. a primary rule copied from an Or alternative)
    void writeAltSequence(Sequence seq, String parent) {
        var altVar = seq.astInfo.varName;
        var altType = seq.astInfo.altType;
        w.append("%s %s = new %s();", typeRef(altType), altVar, typeName(altType));
        w.append("%s = res;", member(altVar, "holder"));
        w.append("%s = %s;", member(altVar, "parent"), parent);
        writeSeqFrom(seq.list, 0, altVar);
        w.append("%s = %s;", member(parent, altVar), altVar);
        w.append("%s = %s;", member(parent, "which"), seq.astInfo.which.get());
    }

    void writeOr(Or or, String parentOuter) {
        if (canPredict(or)) {
            writePredictedOr(or, parentOuter);
            return;
        }
        int id = ++tempCounter;
        var matched = "matched" + id;
        w.append("%s %s = false;", boolType(), matched);
        int fallbackIndex = -1;
        for (int i = 0; i < or.size(); i++) {
            var ch = or.get(i);
            if (ch.isEpsilon()) {
                if (fallbackIndex < 0) fallbackIndex = i;
                continue;
            }
            var first = FirstSet.tokens(ch, tree);
            var nullable = FirstSet.canBeEmpty(ch, tree);
            if (nullable && first.isEmpty()) {
                //pure empty alternative, only use as last resort
                if (fallbackIndex < 0) fallbackIndex = i;
                continue;
            }
            if (!first.isEmpty()) {
                w.append("if (!%s && (%s)) {", matched, tokenMatch(first));
            } else {
                w.append("if (!%s) {", matched);
            }
            var start = "altMark" + id + "_" + i;
            var ex = "altEx" + id + "_" + i;
            w.append("int %s = %s;", start, markExpr());
            beginTry();
            emitAltParse(ch, i, parentOuter, matched, start, nullable);
            catchFailure(ex);
            resetCall(start);
            if (isRecControl()) {
                w.append("res = %s;", nullLiteral());
            }
            endCatch();
            w.append("}");
            if (nullable && fallbackIndex < 0) {
                fallbackIndex = i;
            }
        }
        if (fallbackIndex >= 0) {
            var ch = or.get(fallbackIndex);
            w.append("if (!%s) {", matched);
            emitEmptyAlt(ch, fallbackIndex, parentOuter, matched);
            w.append("}");
        }
        w.append("if (!%s) {", matched);
        throwFailure("expected alternative");
        w.append("}");
    }

    boolean canPredict(Or or) {
        if (isRecControl() || curRule.recInfo != null) return false;
        var firsts = new ArrayList<java.util.Set<Name>>();
        boolean overlap = false;
        for (var ch : or) {
            if (ch.isEpsilon()) continue;
            if (ch.astInfo.altType == null) return false;
            var first = FirstSet.tokens(ch, tree);
            for (var prev : firsts) {
                for (var token : first) {
                    if (prev.contains(token)) {
                        overlap = true;
                        break;
                    }
                }
                if (overlap) break;
            }
            firsts.add(first);
        }
        return overlap && !treeHasActions();
    }

    boolean treeHasActions() {
        if (hasActions == null) {
            hasActions = false;
            for (var decl : tree.rules) {
                if (hasAction(decl.rhs)) {
                    hasActions = true;
                    break;
                }
            }
        }
        return hasActions;
    }

    boolean hasAction(Node node) {
        if (node.action != null) return true;
        if (node.isName()) return node.asName().action != null;
        if (node.isSequence()) {
            for (var ch : node.asSequence()) {
                if (hasAction(ch)) return true;
            }
        } else if (node.isOr()) {
            for (var ch : node.asOr()) {
                if (hasAction(ch)) return true;
            }
        } else if (node.isGroup()) {
            return hasAction(node.asGroup().node);
        } else if (node.isRegex()) {
            return hasAction(node.asRegex().node);
        }
        return false;
    }

    //speculatively parse every alternative that can start at the current token,
    //prefer alternatives whose next token is valid in the caller context, then
    //the one consuming the most input (source order breaks ties).
    void writePredictedOr(Or or, String parentOuter) {
        int id = ++tempCounter;
        var matched = "matched" + id;
        var bestIdx = "predBest" + id;
        var bestEnd = "predEnd" + id;
        var bestNode = "predNode" + id;
        var validIdx = "predValid" + id;
        var validEnd = "predValidEnd" + id;
        var validNode = "predValidNode" + id;
        var anyIdx = "predAny" + id;
        var anyEnd = "predAnyEnd" + id;
        var anyNode = "predAnyNode" + id;
        w.append("%s %s = false;", boolType(), matched);
        w.append("int %s = -1;", bestIdx);
        w.append("int %s = -1;", bestEnd);
        w.append("%s %s = %s;", objectType(), bestNode, objectNull());
        w.append("int %s = -1;", validIdx);
        w.append("int %s = -1;", validEnd);
        w.append("%s %s = %s;", objectType(), validNode, objectNull());
        w.append("int %s = -1;", anyIdx);
        w.append("int %s = -1;", anyEnd);
        w.append("%s %s = %s;", objectType(), anyNode, objectNull());
        var followCond = followCondition(or);
        int fallbackIndex = -1;
        for (int i = 0; i < or.size(); i++) {
            var ch = or.get(i);
            if (ch.isEpsilon()) {
                if (fallbackIndex < 0) fallbackIndex = i;
                continue;
            }
            var first = FirstSet.tokens(ch, tree);
            var nullable = FirstSet.canBeEmpty(ch, tree);
            if (nullable && first.isEmpty()) {
                if (fallbackIndex < 0) fallbackIndex = i;
                continue;
            }
            boolean guarded = !first.isEmpty();
            if (guarded) {
                w.append("if (!%s && (%s)) {", matched, tokenMatch(first));
            }
            var mark = "altMark" + id + "_" + i;
            var ex = "altEx" + id + "_" + i;
            var end = "predAltEnd" + id + "_" + i;
            w.append("int %s = %s;", mark, markExpr());
            beginTry();
            emitProbeAlt(ch, i, parentOuter, id, validIdx, validEnd, validNode,
                    anyIdx, anyEnd, anyNode, end, followCond);
            catchFailure(ex);
            endCatch();
            resetCall(mark);
            if (guarded) w.append("}");
            if (nullable && fallbackIndex < 0) fallbackIndex = i;
        }
        w.append("if (%s >= 0) {", validIdx);
        w.append("%s = %s;", bestIdx, validIdx);
        w.append("%s = %s;", bestEnd, validEnd);
        w.append("%s = %s;", bestNode, validNode);
        w.append("} else if (%s >= 0) {", anyIdx);
        w.append("%s = %s;", bestIdx, anyIdx);
        w.append("%s = %s;", bestEnd, anyEnd);
        w.append("%s = %s;", bestNode, anyNode);
        w.append("}");
        w.append("if (%s >= 0) {", bestIdx);
        w.append("%s = true;", matched);
        resetCall(bestEnd);
        for (int i = 0; i < or.size(); i++) {
            var ch = or.get(i);
            if (ch.isEpsilon() || ch.astInfo.altType == null) continue;
            w.append("if (%s == %d) {", bestIdx, i);
            var parent = parentOuter;
            var altVar = ch.astInfo.varName;
            w.append("%s = %s;", member(parent, altVar), castObject(typeRef(ch.astInfo.altType), bestNode));
            w.append("%s = %s;", member(parent, "which"), ch.astInfo.which.orElse(i + 1));
            w.append("}");
        }
        w.append("} else {");
        if (fallbackIndex >= 0) {
            var ch = or.get(fallbackIndex);
            emitEmptyAlt(ch, fallbackIndex, parentOuter, matched);
        } else {
            throwFailure("expected alternative");
        }
        w.append("}");
    }

    void emitProbeAlt(Node ch, int altIndex, String parentOuter, int id,
                      String validIdx, String validEnd, String validNode,
                      String anyIdx, String anyEnd, String anyNode,
                      String endVar, String followCond) {
        var parent = parentOuter;
        var altVar = ch.astInfo.varName;
        var altType = ch.astInfo.altType;
        w.append("%s %s = new %s();", typeRef(altType), altVar, typeName(altType));
        w.append("%s = res;", member(altVar, "holder"));
        w.append("%s = %s;", member(altVar, "parent"), parent);
        parseAltContent(ch, altVar);
        w.append("int %s = %s;", endVar, markExpr());
        if (followCond != null) {
            w.append("if (%s) {", followCond);
            w.append("if (%s > %s) {", endVar, validEnd);
            w.append("%s = %s;", validEnd, endVar);
            w.append("%s = %d;", validIdx, altIndex);
            w.append("%s = %s;", validNode, altVar);
            w.append("}");
            w.append("}");
        }
        w.append("if (%s > %s) {", endVar, anyEnd);
        w.append("%s = %s;", anyEnd, endVar);
        w.append("%s = %d;", anyIdx, altIndex);
        w.append("%s = %s;", anyNode, altVar);
        w.append("}");
    }

    void emitAltParse(Node ch, int altIndex, String parentOuter, String matched, String start, boolean nullable) {
        if (ch.astInfo.altType != null) {
            var parent = parentOuter;
            var altVar = ch.astInfo.varName;
            var altType = ch.astInfo.altType;
            w.append("%s %s = new %s();", typeRef(altType), altVar, typeName(altType));
            w.append("%s = res;", member(altVar, "holder"));
            w.append("%s = %s;", member(altVar, "parent"), parent);
            parseAltContent(ch, altVar);
            if (nullable) {
                w.append("if (%s == %s) throw new ParseFailure(\"empty alternative\");", markExpr(), start);
            }
            w.append("%s = %s;", member(parent, altVar), altVar);
            w.append("%s = %s;", member(parent, "which"), ch.astInfo.which.orElse(altIndex + 1));
            w.append("%s = true;", matched);
        } else {
            parseAltContent(ch, parentOuter);
            if (nullable) {
                w.append("if (%s == %s) throw new ParseFailure(\"empty alternative\");", markExpr(), start);
            }
            w.append("%s = true;", matched);
        }
    }

    void emitEmptyAlt(Node ch, int altIndex, String parentOuter, String matched) {
        if (ch.astInfo.altType != null) {
            var parent = parentOuter;
            var altVar = ch.astInfo.varName;
            var altType = ch.astInfo.altType;
            w.append("%s %s = new %s();", typeRef(altType), altVar, typeName(altType));
            w.append("%s = res;", member(altVar, "holder"));
            w.append("%s = %s;", member(altVar, "parent"), parent);
            w.append("%s = %s;", member(parent, altVar), altVar);
            w.append("%s = %s;", member(parent, "which"), ch.astInfo.which.orElse(altIndex + 1));
        }
        w.append("%s = true;", matched);
    }

    void parseAltContent(Node ch, String outer) {
        if (ch.isSequence()) {
            writeSeqFrom(ch.asSequence().list, 0, outer);
        } else if (ch.isRegex()) {
            var list = new ArrayList<Node>();
            list.add(ch);
            writeSeqFrom(list, 0, outer);
        } else {
            parseNode(ch, outer);
        }
    }

    void parseNode(Node node, String outer) {
        if (node instanceof Factored) {
            var factored = (Factored) node;
            var target = member(outer, factored.astInfo.varName);
            writeValue(target, factored.name, factored.original.isToken, astTypeFor(factored.original),
                    factored.astInfo.isInLoop, outer);
            return;
        }
        if (node.isEpsilon()) return;
        if (node.isName()) {
            consumer(node.asName(), outer);
        } else if (node.isSequence()) {
            writeSeqFrom(node.asSequence().list, 0, outer);
        } else if (node.isGroup()) {
            parseNode(node.asGroup().node, outer);
        } else if (node.isRegex()) {
            var list = new ArrayList<Node>();
            list.add(node);
            writeSeqFrom(list, 0, outer);
        } else if (node.isOr()) {
            writeOr(node.asOr(), outer);
        } else {
            throw new RuntimeException("invalid node: " + node.getClass());
        }
    }

    AstType astTypeFor(Name name) {
        if (!name.isToken) {
            var decl = tree.getRule(name);
            if (decl != null && decl.retType != null) return decl.retType;
        }
        return name.astInfo.nodeType != null ? name.astInfo.nodeType : new AstType(name.name);
    }

    void consumer(Name name, String outer) {
        if (isRecControl()) {
            recConsumer(name);
            return;
        }
        var lhs = member(outer, name.astInfo.varName);
        var rhs = name.isToken ? tokenCall(name) : ruleCall(name, followArg(name));
        writeValue(lhs, rhs, name.isToken, astTypeFor(name), name.astInfo.isInLoop, outer);
        if (name.action != null) {
            w.append(trimAction(name.action));
        }
    }

    void writeValue(String target, String rhs, boolean isToken, AstType nodeType, boolean isLoop, String parent) {
        if (isToken) {
            if (isLoop) addToList(target, rhs);
            else assign(target, rhs);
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

    void recConsumer(Name name) {
        var followArg = followArg(name);
        if (index == 0) {
            var arg = "";
            if (!name.args2.isEmpty()) {
                arg = name.args2.get(0).name;
            }
            if (name.astInfo.isPrimary) {
                w.append("res = %s;", callRule(name.name, arg, followArg));
            } else {
                var type = tree.getRule(name).retType;
                w.append("%s tmp = %s;", typeRef(type), callRule(name.name, arg, followArg));
            }
        } else {
            if (prev != null && prev.astInfo.isPrimary) {
                w.append("res = %s;", callRule(name.name, "res", followArg));
            } else {
                w.append("res = %s;", callRule(name.name, "tmp", followArg));
            }
        }
    }

    String trimAction(String act) {
        return act.substring(2, act.length() - 2);
    }

    void writeSeqFrom(List<Node> nodes, int start, String outer) {
        for (int i = start; i < nodes.size(); i++) {
            index = i;
            prev = i > 0 ? nodes.get(i - 1) : null;
            var node = nodes.get(i);
            if (node.isRegex()) {
                writeRegexAt(nodes, i, outer);
                return;
            }
            parseNode(node, outer);
        }
    }

    void writeRegexAt(List<Node> nodes, int at, String outer) {
        var regex = nodes.get(at).asRegex();
        var body = regex.node;
        var fieldVar = body.astInfo.varName != null ? body.astInfo.varName : regex.astInfo.varName;
        var field = fieldVar != null ? member(outer, fieldVar) : null;
        int id = ++tempCounter;
        if (regex.isOptional()) {
            writeOptionalAt(nodes, at, outer, body, field, id);
        } else {
            if (field == null) throw new RuntimeException("loop without ast field in rule " + curRule.ref);
            writeLoopAt(nodes, at, outer, body, field, regex.isPlus(), id);
        }
    }

    void writeBody(Node body, String outer) {
        //restore sequence context for body (index/prev are already set by caller)
        parseNode(body, outer);
    }

    static class Snap {
        String field;
        String var;
        AstType type;
        boolean list;
    }

    Map<String, Snap> suffixSnapshots(List<Node> nodes, int start, String outer) {
        var res = new LinkedHashMap<String, Snap>();
        for (int i = start; i < nodes.size(); i++) {
            collectSnap(nodes.get(i), outer, res);
        }
        return res;
    }

    void collectSnap(Node node, String outer, Map<String, Snap> res) {
        if (node.isName()) {
            addSnap(node.astInfo, outer, res, false, astTypeFor(node.asName()));
        } else if (node instanceof Factored) {
            var f = (Factored) node;
            addSnap(f.astInfo, outer, res, false, astTypeFor(f.original));
        } else if (node.isRegex()) {
            var regex = node.asRegex();
            var body = regex.node;
            if (regex.isOptional()) {
                collectSnap(body, outer, res);
            } else {
                var varName = body.astInfo.varName != null ? body.astInfo.varName : regex.astInfo.varName;
                if (varName != null) {
                    var snap = new Snap();
                    snap.field = member(outer, varName);
                    snap.var = "snap" + (++tempCounter);
                    snap.list = true;
                    snap.type = body.astInfo.nodeType;
                    res.putIfAbsent("L:" + varName, snap);
                }
            }
        } else if (node.isSequence()) {
            for (var ch : node.asSequence()) collectSnap(ch, outer, res);
        } else if (node.isOr()) {
            for (var ch : node.asOr()) collectSnap(ch, outer, res);
        } else if (node.isGroup()) {
            collectSnap(node.asGroup().node, outer, res);
        }
    }

    void addSnap(AstInfo info, String outer, Map<String, Snap> res, boolean list, AstType type) {
        if (info.varName == null) return;
        var snap = new Snap();
        snap.field = member(outer, info.varName);
        snap.var = "snap" + (++tempCounter);
        snap.type = type != null ? type : info.nodeType;
        snap.list = list;
        res.putIfAbsent((list ? "L:" : "S:") + info.varName, snap);
    }

    void snapshotDecls(Map<String, Snap> snaps) {
        for (var snap : snaps.values()) {
            if (snap.list) {
                w.append("int %s = %s;", snap.var, listSizeExpr(snap.field));
            } else {
                w.append("%s %s = %s;", typeRef(snap.type), snap.var, snap.field);
            }
        }
    }

    void restoreDecls(Map<String, Snap> snaps) {
        for (var snap : snaps.values()) {
            if (snap.list) {
                listTruncate(snap.field, snap.var);
            } else {
                assign(snap.field, snap.var);
            }
        }
    }

    void writeOptionalAt(List<Node> nodes, int at, String outer, Node body, String field, int id) {
        var optMark = "optMark" + id;
        var optTaken = "optTaken" + id;
        w.append("int %s = %s;", optMark, markExpr());
        w.append("%s %s = false;", boolType(), optTaken);
        beginTry();
        writeBody(body, outer);
        w.append("%s = true;", optTaken);
        catchFailure("optEx" + id);
        resetCall(optMark);
        endCatch();

        var snaps = suffixSnapshots(nodes, at + 1, outer);
        snapshotDecls(snaps);
        w.append("while (true) {");
        var suffixMark = "suffixMark" + id;
        var suffixEx = "suffixEx" + id;
        w.append("int %s = %s;", suffixMark, markExpr());
        beginTry();
        writeSeqFrom(nodes, at + 1, outer);
        w.append("break;");
        catchFailure(suffixEx);
        resetCall(suffixMark);
        restoreDecls(snaps);
        w.append("if (!%s) {", optTaken);
        rethrowFailure(suffixEx);
        w.append("}");
        if (field != null) {
            scalarNull(field);
        }
        resetCall(optMark);
        w.append("%s = false;", optTaken);
        endCatch();
        w.append("}");
    }

    void writeLoopAt(List<Node> nodes, int at, String outer, Node body, String field, boolean plus, int id) {
        if (plus) {
            //mandatory first iteration
            var firstMark = "firstMark" + id;
            var firstSize = "firstSize" + id;
            var firstEx = "firstEx" + id;
            w.append("int %s = %s;", firstMark, markExpr());
            w.append("int %s = %s;", firstSize, listSizeExpr(field));
            beginTry();
            writeBody(body, outer);
            w.append("if (%s == %s) {", markExpr(), firstMark);
            resetCall(firstMark);
            listTruncate(field, firstSize);
            w.append("}");
            catchFailure(firstEx);
            resetCall(firstMark);
            listTruncate(field, firstSize);
            w.append("throw %s;", firstEx);
            endCatch();
        }

        var marks = "greedyMarks" + id;
        var sizes = "greedySizes" + id;
        intListDecl(marks);
        intListDecl(sizes);
        w.append("while (true) {");
        var iterMark = "iterMark" + id;
        var iterSize = "iterSize" + id;
        var iterEx = "iterEx" + id;
        w.append("int %s = %s;", iterMark, markExpr());
        w.append("int %s = %s;", iterSize, listSizeExpr(field));
        beginTry();
        writeBody(body, outer);
        w.append("if (%s == %s) {", markExpr(), iterMark);
        resetCall(iterMark);
        listTruncate(field, iterSize);
        w.append("break;");
        w.append("}");
        intListAdd(marks, iterMark);
        intListAdd(sizes, iterSize);
        catchFailure(iterEx);
        resetCall(iterMark);
        listTruncate(field, iterSize);
        w.append("break;");
        endCatch();
        w.append("}");

        var snaps = suffixSnapshots(nodes, at + 1, outer);
        snapshotDecls(snaps);
        w.append("while (true) {");
        var suffixMark = "suffixMark" + id;
        var suffixEx = "suffixEx" + id;
        w.append("int %s = %s;", suffixMark, markExpr());
        beginTry();
        writeSeqFrom(nodes, at + 1, outer);
        w.append("break;");
        catchFailure(suffixEx);
        resetCall(suffixMark);
        restoreDecls(snaps);
        w.append("if (%s) {", intListEmptyExpr(marks));
        rethrowFailure(suffixEx);
        w.append("}");
        var before = "beforeMark" + id;
        var beforeSize = "beforeSize" + id;
        intListPop(marks, before);
        intListPop(sizes, beforeSize);
        resetCall(before);
        listTruncate(field, beforeSize);
        endCatch();
        w.append("}");
    }
}
