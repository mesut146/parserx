package mesut.parserx.nodes;

import mesut.parserx.gen.lldfa.RecursionHandler;
import mesut.parserx.gen.AstType;
import mesut.parserx.gen.lr.TreeInfo;
import mesut.parserx.utils.Debug;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class RuleDecl {

    public Name ref;
    public Node rhs;
    public int index;
    public Optional<Integer> which = Optional.empty();//no alt or alt number
    public AstType retType;//ast type;
    public TreeInfo.TransformInfo transformInfo;
    public RecursionHandler.Info recInfo;
    public List<Parameter> parameterList = new ArrayList<>();

    public RuleDecl(String name, Node rhs) {
        this(new Name(name), rhs);
    }

    public RuleDecl(Name ref, Node rhs) {
        if (ref.name.equals("EOF")) {
            throw new RuntimeException("rule name 'EOF' is reserved use another");
        }
        this.ref = ref;
        this.rhs = rhs;
    }

    public String getName() {
        return ref.toString();
    }

    public String baseName() {
        return ref.name;
    }

    @Override
    public String toString() {
        String s = ref.name;
        if (!parameterList.isEmpty()) {
            s += "[" + NodeList.join(parameterList, ", ") + "]";
        }
        s += ": " + rhs + ";";

        if (Debug.printRuleIndex) {
            return "/*" + index + "*/ " + s;
        }
        return s;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        var other = (RuleDecl) o;
        return Objects.equals(ref, other.ref) && which.equals(other.which);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ref, which);
    }

}
