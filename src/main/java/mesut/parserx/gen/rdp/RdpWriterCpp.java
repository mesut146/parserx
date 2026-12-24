package mesut.parserx.gen.rdp;

import mesut.parserx.gen.AstType;
import mesut.parserx.gen.CodeWriter;
import mesut.parserx.nodes.*;

import java.util.stream.Collectors;

public class RdpWriterCpp extends RdpWriterBase {
    public RdpWriterCpp(CodeWriter w, Tree tree, RdpFollowSet followSet, RdpFollowTable followTable) {
        super(w, tree, followSet, followTable);
    }

    @Override
    protected String failType() {
        return "ParseFailure";
    }

    @Override
    protected String boolType() {
        return "bool";
    }

    @Override
    protected String tokenMatch(java.util.Set<Name> tokens) {
        return mesut.parserx.gen.ParserUtils.cppLoopExpr(tokens);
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
        w.append("} catch (ParseFailure& %s) {", varName);
    }

    @Override
    protected void endCatch() {
        w.append("}");
    }

    @Override
    protected String member(String obj, String field) {
        return obj + "->" + field;
    }

    @Override
    protected void assign(String target, String rhs) {
        w.append("%s = %s;", target, rhs);
    }

    @Override
    protected void addToList(String target, String rhs) {
        w.append("%s.push_back(%s);", target, rhs);
    }

    @Override
    protected void setParent(String child, String parent) {
        w.append("%s->parent = %s;", child, parent);
    }

    @Override
    protected String tokenCall(Name name) {
        return String.format("expect(Tokens::%s, \"%s\")", name.name, name.name);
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
        return "followCtx.has(ts.la->type)";
    }

    @Override
    protected String typeName(AstType type) {
        return type.cpp();
    }

    @Override
    protected String typeRef(AstType type) {
        return type.cpp() + "*";
    }

    @Override
    protected String nullLiteral() {
        return "nullptr";
    }

    @Override
    protected String objectType() {
        return "void*";
    }

    @Override
    protected String objectNull() {
        return "nullptr";
    }

    @Override
    protected String castObject(String typeRef, String expr) {
        return "static_cast<" + typeRef + ">(" + expr + ")";
    }

    @Override
    protected String listSizeExpr(String expr) {
        return "(int) " + expr + ".size()";
    }

    @Override
    protected void listTruncate(String expr, String sizeVar) {
        w.append("%s.resize(%s);", expr, sizeVar);
    }

    @Override
    protected void intListDecl(String name) {
        w.append("std::vector<int> %s;", name);
    }

    @Override
    protected void intListAdd(String list, String expr) {
        w.append("%s.push_back(%s);", list, expr);
    }

    @Override
    protected void intListPop(String list, String varName) {
        w.append("int %s = %s.back();", varName, list);
        w.append("%s.pop_back();", list);
    }

    @Override
    protected String intListEmptyExpr(String list) {
        return list + ".empty()";
    }

    @Override
    protected void scalarNull(String target) {
        w.append("%s = nullptr;", target);
    }

    @Override
    protected void rethrowFailure(String var) {
        w.append("throw;");
    }
}
