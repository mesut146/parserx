package mesut.parserx.gen;

import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.Node;
import mesut.parserx.nodes.RuleDecl;
import mesut.parserx.nodes.Sequence;
import mesut.parserx.nodes.Tree;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

//common part of ll(LlItem) and lr(LrItem) items
public abstract class ItemBase {
    public RuleDecl rule;
    public Sequence rhs;
    public int dotPos;
    public boolean first = false;

    protected ItemBase(RuleDecl rule, int dotPos) {
        this.rule = rule;
        this.dotPos = dotPos;
        this.rhs = rule.rhs.asSequence();
        if (isEpsilon()) {
            //act as reduce
            this.dotPos = 1;
        }
    }

    public static boolean isEpsilon(RuleDecl decl) {
        var rhs = decl.rhs.asSequence();
        if (rhs.size() == 1) {
            return rhs.get(0).isEpsilon();
        }
        return false;
    }

    public boolean isEpsilon() {
        return isEpsilon(rule);
    }

    public Node getNode(int pos) {
        var s = rule.rhs.asSequence();
        if (pos < s.size()) {
            return s.get(pos);
        }
        return null;
    }

    //without lookahead
    public boolean isSame(ItemBase other) {
        return dotPos == other.dotPos && rule.equals(other.rule);
    }

    //usable symbols after dot, stops at first non-empty symbol
    protected List<Map.Entry<Node, Integer>> getSyms(Tree tree, boolean skipEpsilon) {
        List<Map.Entry<Node, Integer>> list = new ArrayList<>();
        for (int i = dotPos; i < rhs.size(); i++) {
            var node = getNode(i);
            if (skipEpsilon && node.isEpsilon()) continue;
            list.add(new AbstractMap.SimpleEntry<>(node, i));
            if (!FirstSet.canBeEmpty(node, tree)) {
                break;
            }
        }
        return list;
    }

    //first tokens after pos, plus lookAhead when the suffix can be empty
    protected Set<Name> followAfter(Tree tree, int pos, Set<Name> lookAhead) {
        var res = new HashSet<Name>();
        var allEmpty = true;
        for (int i = pos + 1; i < rhs.size(); ) {
            var node = rhs.get(i);
            res.addAll(FirstSet.tokens(node, tree));
            if (FirstSet.canBeEmpty(node, tree)) {
                i++;
            } else {
                allEmpty = false;
                break;
            }
        }
        if (allEmpty) {
            res.addAll(lookAhead);
        }
        return res;
    }

    //rule with dot at the current position
    protected String formatProduction() {
        var sb = new StringBuilder();
        Sequence rhs = rule.rhs.asSequence();
        for (int i = 0; i < rhs.size(); i++) {
            if (i == dotPos) {
                sb.append(". ");
            }
            sb.append(rhs.get(i));
            if (i < rhs.size() - 1) {
                sb.append(" ");
            }
        }
        if (rhs.size() == dotPos) {
            sb.append(".");
        }
        return sb.toString();
    }

    public abstract boolean isReduce(Tree tree);
}
