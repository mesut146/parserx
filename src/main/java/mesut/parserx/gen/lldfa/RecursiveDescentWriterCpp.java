package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.AstType;
import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.FirstSet;
import mesut.parserx.gen.ParserUtils;
import mesut.parserx.nodes.*;

import java.util.Set;

//writes c++ code for a grammar node
public class RecursiveDescentWriterCpp extends RecursiveDescentWriterBase {
    public RecursiveDescentWriterCpp(CodeWriter w, Tree tree) {
        super(w, tree);
    }

    public RecursiveDescentWriterCpp(CodeWriter w, Tree tree, LlKLookahead llk) {
        super(w, tree, llk);
    }

    @Override
    protected String loopCondition(Set<Name> set) {
        return ParserUtils.cppLoopExpr(set);
    }

    @Override
    protected void writeError(Or or) {
        w.append("else throw std::runtime_error(\"expecting one of %s got: \" + ts.la->toString());", FirstSet.tokens(or, tree));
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
        return String.format("ts.consume(Tokens::%s, \"%s\")", name.name, name.name);
    }

    @Override
    protected String ruleCall(Name name) {
        return name.name + "(" + joinArgs(name) + ")";
    }

    @Override
    protected String tokenIdExpr(Name token) {
        return ParserUtils.isEof(token) ? ParserUtils.tokens + "::EOF_" : ParserUtils.tokens + "::" + token.name;
    }

    @Override
    protected String lookaheadTypeExpr(int offset) {
        return offset == 0 ? "ts.la->type" : "ts.peek(" + offset + ")";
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
    protected String intListEmptyExpr(String list) {
        return list + ".empty()";
    }

    @Override
    protected void writeIntListDecl(String name) {
        w.append("std::vector<int> %s;", name);
    }

    @Override
    protected void writeIntListAdd(String list, String expr) {
        w.append("%s.push_back(%s);", list, expr);
    }

    @Override
    protected void writeIntListPop(String list, String varName) {
        w.append("int %s = %s.back();", varName, list);
        w.append("%s.pop_back();", list);
    }

    @Override
    protected void writeScalarSnapshot(String var, AstType type, String expr) {
        w.append("%s %s = %s;", typeRef(type), var, expr);
    }

    @Override
    protected void writeScalarRestore(String expr, String var) {
        w.append("%s = %s;", expr, var);
    }

    @Override
    protected void writeListSizeSnapshot(String var, String expr) {
        w.append("int %s = %s.size();", var, expr);
    }

    @Override
    protected void writeListRestore(String var, String expr) {
        w.append("%s.erase(%s.begin() + %s, %s.end());", expr, expr, var, expr);
    }

    @Override
    protected void writeCatch(int gid) {
        w.append("} catch (...) {");
    }

    @Override
    protected void writeIterationCatch(int gid) {
        w.append("} catch (...) {");
    }

    @Override
    protected void writeRethrow(int gid) {
        w.append("throw;");
    }
}
