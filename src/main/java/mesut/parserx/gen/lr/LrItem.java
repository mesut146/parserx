package mesut.parserx.gen.lr;

import mesut.parserx.gen.FirstSet;
import mesut.parserx.gen.ItemBase;
import mesut.parserx.nodes.*;

import java.util.*;

public class LrItem extends ItemBase {
    public Set<Name> lookAhead = new HashSet<>();
    public List<LrItem> next = new ArrayList<>();
    public LrItemSet set;
    public int id = -1;
    int hash = -1;

    public LrItem(RuleDecl rule, int dotPos, int id) {
        super(rule, dotPos);
        this.id = id;
    }

    public LrItem(LrItem item, int dotPos, int id) {
        this(item.rule, dotPos, id);
        this.lookAhead = new HashSet<>(item.lookAhead);
        this.id = item.id;
        item.next.add(this);
    }

    @Override
    public boolean isReduce(Tree tree) {
        return dotPos == rhs.size() || isEpsilon();
    }

    @Override
    public String toString() {
        return toString2(null);
    }

    public String toString2(Tree tree) {
        var sb = new StringBuilder();
        sb.append(id);
        sb.append(" ");
        sb.append(rule.ref);
        sb.append(": ");
        sb.append(formatProduction());
        sb.append(" , ");
        sb.append(NodeList.join(new ArrayList<>(lookAhead), "/"));
        return sb.toString();
    }

    //usable symbols after dot
    public List<Map.Entry<Node, Integer>> getSyms(Tree tree) {
        return getSyms(tree, false);
    }

    //first set of follow of dot node
    public Set<Name> follow(Tree tree, int pos) {
        if (pos + 1 == rhs.size()) {
            //last node takes parent la
            return lookAhead;
        }
        var rest = new Sequence(rhs.list.subList(pos + 1, rhs.size()));
        var res = FirstSet.tokens(rest, tree);
        if (FirstSet.canBeEmpty(rest, tree)) {
            //no end, parent la is carried
            res.addAll(lookAhead);
        }
        return res;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (other == null || getClass() != other.getClass()) return false;
        var item = (LrItem) other;
        return sameLa(item);
    }

    public boolean sameLa(LrItem other) {
        return isSame(other) && lookAhead.equals(other.lookAhead);
    }

    @Override
    public int hashCode() {
        if (hash == -1) {
            //lookahead may change later so consider initial set
            hash = Objects.hash(rule, dotPos, lookAhead);
        }
        return hash;
    }
}
