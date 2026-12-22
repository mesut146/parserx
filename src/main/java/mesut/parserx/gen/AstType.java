package mesut.parserx.gen;

//qualified ast type;
public class AstType {
    public String name;
    public AstType scope;

    public AstType(String name) {
        this.name = name;
    }

    public AstType(AstType scope, String name) {
        this.scope = scope;
        this.name = name;
    }

    public AstType(String scope, String name) {
        this.scope = new AstType(scope);
        this.name = name;
    }


    @Override
    public String toString() {
        if (scope == null) {
            return name;
        }
        return scope + "." + name;
    }

    public String cpp() {
        if (scope == null) {
            return name;
        }
        return scope.cpp() + "::" + name;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof AstType)) return false;
        AstType type = (AstType) o;
        return toString().equals(type.toString());
    }
}
