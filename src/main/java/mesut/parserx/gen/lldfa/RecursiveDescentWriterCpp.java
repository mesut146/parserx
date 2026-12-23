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
        return name.name + "()";
    }

    @Override
    protected String typeName(AstType type) {
        return type.cpp();
    }

    @Override
    protected String typeRef(AstType type) {
        return type.cpp() + "*";
    }
}
