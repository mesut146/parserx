package mesut.parserx.gen.lldfa;

import mesut.parserx.nodes.Node;

import java.util.ArrayList;
import java.util.List;

public class LLTransition {
    LlItemSet from;
    LlItemSet target;
    Node symbol;
    List<ItemPair> pairs = new ArrayList<>();

    public LLTransition(LlItemSet from, LlItemSet target, Node symbol) {
        this.from = from;
        this.symbol = symbol;
        this.target = target;
    }

    @Override
    public String toString() {
        return "LLTransition{" +
                "from=" + from.stateId +
                ", target=" + target.stateId +
                ", symbol=" + symbol +
                '}';
    }

    public static class ItemPair {
        public LlItem origin;
        public LlItem target;

        public ItemPair(LlItem origin, LlItem target) {
            this.origin = origin;
            this.target = target;
        }
    }
}