package mesut.parserx.gen.rdp;

import mesut.parserx.gen.AstType;
import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.ParserUtils;
import mesut.parserx.nodes.*;

import java.util.stream.Collectors;

public class RdpWriterJava extends RdpWriterBase {
    public RdpWriterJava(CodeWriter w, Tree tree, RdpFollowSet followSet, RdpFollowTable followTable) {
        super(w, tree, followSet, followTable);
    }

    @Override
    protected String failType() {
        return "ParseFailure";
    }

    @Override
    protected String boolType() {
        return "boolean";
    }

    @Override
    protected String tokenMatch(java.util.Set<Name> tokens) {
        return mesut.parserx.gen.ParserUtils.loopExpr(tokens, "ts.la.type");
    }

    @Override
    protected String markExpr() {
        return "ts.mark()";
    }

    @Override
    protected void resetCall(String markVar) {
        w.append("ts.reset(%s);", markVar);
    }

    @Override
    protected void throwFailure(String msg) {
        w.append("throw reportFailure(\"%s\");", msg);
    }

    @Override
    protected void beginTry() {
        w.append("try {");
    }

    @Override
    protected void catchFailure(String varName) {
        w.down();
        w.append("} catch (ParseFailure %s) {", varName);
    }

    @Override
    protected void endCatch() {
        w.append("}");
    }

    @Override
    protected String member(String obj, String field) {
        return obj + "." + field;
    }

    @Override
    protected void assign(String target, String rhs) {
        w.append("%s = %s;", target, rhs);
    }

    @Override
    protected void addToList(String target, String rhs) {
        w.append("%s.add(%s);", target, rhs);
    }

    @Override
    protected void setParent(String child, String parent) {
        w.append("%s.parent = %s;", child, parent);
    }

    @Override
    protected String tokenCall(Name name) {
        return String.format("expect(%s.%s, \"%s\")", ParserUtils.tokens, name.name, name.name);
    }

    @Override
    protected String ruleCall(Name name, String followArg) {
        var args = name.args2.stream().map(p -> p.name).collect(Collectors.joining(", "));
        return callRule(name.name, args, followArg);
    }

    @Override
    protected String followExpr(RdpFollowTable.Entry entry, boolean inherit) {
        if (entry == null) return inherit ? "followCtx" : "rdpFollowEmpty";
        if (!inherit) return "rdpFollowConst" + entry.id;
        return "followUnion(rdpFollowConst" + entry.id + ", followCtx)";
    }

    @Override
    protected String followHasExpr() {
        return "followCtx.has(ts.la.type)";
    }

    @Override
    protected String typeName(AstType type) {
        return type.toString();
    }

    @Override
    protected String typeRef(AstType type) {
        return type.toString();
    }

    @Override
    protected String nullLiteral() {
        return "null";
    }

    @Override
    protected String objectType() {
        return "Object";
    }

    @Override
    protected String objectNull() {
        return "null";
    }

    @Override
    protected String castObject(String typeRef, String expr) {
        return "(" + typeRef + ") " + expr;
    }

    @Override
    protected String listSizeExpr(String expr) {
        return expr + ".size()";
    }

    @Override
    protected void listTruncate(String expr, String sizeVar) {
        w.append("%s.subList(%s, %s.size()).clear();", expr, sizeVar, expr);
    }

    @Override
    protected void intListDecl(String name) {
        w.append("java.util.ArrayList<Integer> %s = new java.util.ArrayList<>();", name);
    }

    @Override
    protected void intListAdd(String list, String expr) {
        w.append("%s.add(%s);", list, expr);
    }

    @Override
    protected void intListPop(String list, String varName) {
        w.append("int %s = %s.remove(%s.size() - 1);", varName, list, list);
    }

    @Override
    protected String intListEmptyExpr(String list) {
        return list + ".isEmpty()";
    }

    @Override
    protected void scalarNull(String target) {
        w.append("%s = null;", target);
    }

    @Override
    protected void rethrowFailure(String var) {
        w.append("throw %s;", var);
    }
}
