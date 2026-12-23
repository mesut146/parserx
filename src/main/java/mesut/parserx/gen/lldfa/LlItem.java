package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.FirstSet;
import mesut.parserx.gen.ItemBase;
import mesut.parserx.nodes.*;
import mesut.parserx.utils.Debug;

import java.util.*;

public class LlItem extends ItemBase {
    public Set<Name> lookAhead = new TreeSet<>();
    public Set<Integer> ids = new TreeSet<>();
    public Set<LlItemSet> gotoSet = new HashSet<>();
    public boolean[] closured;
    public List<LlItem> parents = new ArrayList<>();//the ones created us
    public Set<LlItem> prev = new LinkedHashSet<>();//prev item
    public HashSet<LlItem> firstParents = new HashSet<>();
    //item is part of a factor expansion and must use normal transitions
    public boolean inFactor = false;

    public LlItem(RuleDecl rule, int dotPos, int id) {
        super(rule, dotPos);
        ids.add(id);
        closured = new boolean[rhs.size()];
    }

    public LlItem(LlItem item, int dotPos, int id) {
        this(item.rule, dotPos, id);
        this.lookAhead.addAll(item.lookAhead);
        this.gotoSet = item.gotoSet;
        this.ids = new HashSet<>(item.ids);
        this.prev.add(item);
        this.first = item.first;
        this.firstParents = item.firstParents;
        this.inFactor = item.inFactor;
    }

    //dot end or rest is empty
    @Override
    public boolean isReduce(Tree tree) {
        for (int i = dotPos; i < rhs.size(); i++) {
            if (!FirstSet.canBeEmpty(rhs.get(i), tree)) return false;
        }
        return true;
    }

    public boolean isFinalReduce(Tree tree) {
        return first && isReduce(tree);
    }

    @Override
    public String toString() {
        var sb = new StringBuilder();
        sb.append(rule.ref);
        rule.which.ifPresent(integer -> sb.append("#").append(integer));
        sb.append(": ");
        sb.append(formatProduction());
        if (!lookAhead.isEmpty() && Debug.printLookahead) {
            sb.append(" , ");
            sb.append(NodeList.join(new ArrayList<>(lookAhead), "/"));
        }
        sb.append(" ").append(ids);
        return sb.toString();
    }

    public List<Map.Entry<Node, Integer>> getSyms(Tree tree) {
        return getSyms(tree, true);
    }

    //first set of follow of pos node
    public Set<Name> follow(Tree tree, int pos) {
        var res = new HashSet<Name>();
        if (getNode(pos).isStar()) {
            res.addAll(FirstSet.tokens(getNode(pos), tree));
        }
        res.addAll(followAfter(tree, pos, lookAhead));
        return res;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (other == null || getClass() != other.getClass()) return false;

        var item = (LlItem) other;
        return isSame(item) && lookAhead.equals(item.lookAhead);
    }

    @Override
    public int hashCode() {
        //lookahead may change later so consider initial set
        //return Objects.hash(rule, dotPos, lookAhead);
        return Objects.hash(rule, dotPos, ids);
    }
}
