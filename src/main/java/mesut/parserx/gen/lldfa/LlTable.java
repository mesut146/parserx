package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.FirstSet;
import mesut.parserx.gen.IdMap;
import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.Tree;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

//backend neutral encoded decision tables for ll parsers
public class LlTable {
    public static class State {
        //token id -> packed (alt | target << 6)
        public final List<int[]> transitions = new ArrayList<>();
    }

    public static class Rule {
        //index 0 is unused, state ids are 1-based
        public final List<State> states = new ArrayList<>();
    }

    public final List<Rule> rules = new ArrayList<>();
    public int tokenCount;

    public static LlTable build(Tree tree, LLDfaBuilder builder, IdMap idMap) {
        var table = new LlTable();
        table.tokenCount = idMap.lastTokenId + 1;
        for (var entry : builder.rules.entrySet()) {
            var rule = new Rule();
            var stateIdMap = new HashMap<Integer, Integer>();
            int id = 0;
            for (var state : entry.getValue()) {
                stateIdMap.put(state.stateId, ++id);
            }
            for (int i = 0; i <= id; i++) {
                rule.states.add(new State());
            }
            for (var state : entry.getValue()) {
                var out = rule.states.get(stateIdMap.get(state.stateId));
                for (var tr : state.transitions) {
                    Set<Name> firstSet;
                    if (!tr.symbol.asName().isToken) {
                        firstSet = FirstSet.tokens(tr.symbol, tree);
                    } else {
                        firstSet = new HashSet<>();
                        firstSet.add(tr.symbol.asName());
                    }
                    for (var token : firstSet) {
                        int target = stateIdMap.get(tr.target.stateId);
                        int alt = tr.target.which.orElse(0);
                        out.transitions.add(new int[]{idMap.getId(token), alt | (target << 6)});
                    }
                }
            }
            table.rules.add(rule);
        }
        return table;
    }

    //flat packed representation shared by java and cpp backends
    public List<Integer> flatData() {
        var data = new ArrayList<Integer>();
        data.add(rules.size());
        data.add(tokenCount);
        for (var rule : rules) {
            data.add(rule.states.size() - 1);
            for (int i = 1; i < rule.states.size(); i++) {
                var state = rule.states.get(i);
                data.add(state.transitions.size());
                for (var tr : state.transitions) {
                    data.add(tr[0]);
                    data.add(tr[1]);
                }
            }
        }
        return data;
    }

    //java template expects packed char string
    public String javaPacked(java.util.function.IntFunction<String> octal) {
        var sb = new StringBuilder();
        sb.append("\"");
        for (var value : flatData()) {
            sb.append(octal.apply(value));
        }
        sb.append("\"");
        return sb.toString();
    }
}
