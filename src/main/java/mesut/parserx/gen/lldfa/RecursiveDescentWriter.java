package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.AstType;
import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.FirstSet;
import mesut.parserx.gen.ParserUtils;
import mesut.parserx.nodes.*;

import java.util.Set;

public class RecursiveDescentWriter extends RecursiveDescentWriterBase {
    public RecursiveDescentWriter(CodeWriter w, Tree tree) {
        super(w, tree);
    }

    @Override
    protected String loopCondition(Set<Name> set) {
        return ParserUtils.loopExpr(set, "ts.la.type");
    }

    @Override
    protected void writeError(Or or) {
        w.append("else throw new RuntimeException(\"expecting one of %s got: \"+ts.la);", FirstSet.tokens(or, tree));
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
        return String.format("ts.consume(%s.%s, \"%s\")", ParserUtils.tokens, name.name, name.name);
    }

    @Override
    protected String ruleCall(Name name) {
        return name.name + "(" + joinArgs(name) + ")";
    }

    @Override
    protected String typeName(AstType type) {
        return type.toString();
    }

    @Override
    protected String typeRef(AstType type) {
        return type.toString();
    }
}
