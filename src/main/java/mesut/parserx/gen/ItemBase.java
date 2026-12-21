package mesut.parserx.gen;

import mesut.parserx.nodes.Node;
import mesut.parserx.nodes.RuleDecl;
import mesut.parserx.nodes.Sequence;
import mesut.parserx.nodes.Tree;

//common part of ll(Item) and lr(LrItem) items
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

    public abstract boolean isReduce(Tree tree);
}
