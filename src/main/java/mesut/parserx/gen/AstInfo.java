package mesut.parserx.gen;

import mesut.parserx.gen.AstType;

import java.util.Optional;

public class AstInfo {
    public String varName;
    public String outerVar;
    public AstType nodeType;
    //class generated for an alternative of an Or
    public AstType altType;
    public boolean isFactor;//no assign
    public boolean isLocal;
    public boolean isInLoop;
    public boolean isPrimary;
    public Optional<Integer> which = Optional.empty();

    public AstInfo copy() {
        AstInfo res = new AstInfo();
        res.varName = varName;
        res.outerVar = outerVar;
        res.nodeType = nodeType;
        res.altType = altType;
        res.isFactor = isFactor;
        res.isLocal = isLocal;
        res.isInLoop = isInLoop;
        res.which = which;
        res.isPrimary = isPrimary;
        return res;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("{");
        if (isLocal) {
            sb.append("local ").append(varName);
        } else if (isFactor) {
            sb.append("factor ").append(varName);
        } else {
            sb.append(String.format("%s.%s", outerVar, varName));
        }
        if (which.isPresent()) {
            sb.append(" #").append(which);
        }
        sb.append('}');
        return sb.toString();
    }
}
