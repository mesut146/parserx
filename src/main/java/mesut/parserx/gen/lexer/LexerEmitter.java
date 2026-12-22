package mesut.parserx.gen.lexer;

import mesut.parserx.dfa.NFA;
import mesut.parserx.dfa.Transition;
import mesut.parserx.nodes.Node;
import mesut.parserx.nodes.Range;
import mesut.parserx.utils.UnicodeUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static mesut.parserx.gen.lexer.LexerGenerator.makeOctal;

//shared table/data emitters for java and c++ lexer backends
public class LexerEmitter {
    static final int COLUMN = 20;

    public static String modeDecls(NFA dfa, boolean java) {
        var sb = new StringBuilder();
        for (var mode : dfa.modes.entrySet()) {
            sb.append(String.format("    %s int %s = %d;\n", java ? "static final" : "static const", mode.getKey(), mode.getValue().id));
        }
        return sb.toString();
    }

    public static String modeMap(LexerGenerator gen) {
        var sb = new StringBuilder();
        for (int i = 0; i < gen.mode_arr.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(gen.mode_arr[i]);
        }
        return sb.toString();
    }

    public static String printModes(NFA dfa) {
        var sb = new StringBuilder();
        for (var mode : dfa.modes.entrySet()) {
            sb.append(String.format("case %d: return \"%s\";\n", mode.getValue().id, mode.getKey()));
        }
        return sb.toString();
    }

    public static String actionCases(LexerGenerator gen) {
        if (gen.actions == null) return "";
        var sb = new StringBuilder();
        for (var state : gen.dfa.it()) {
            if (!state.accepting) continue;
            var action = gen.actions[state.id];
            if (action == null) continue;
            sb.append(String.format("case %d:{\n", state.id));
            sb.append(action, 2, action.length() - 2);
            sb.append("\nbreak;\n}\n");
        }
        return sb.toString();
    }

    public static TreeSet<Map.Entry<Node, Integer>> sortedRanges(NFA dfa) {
        var entries = new TreeSet<Map.Entry<Node, Integer>>(Map.Entry.comparingByValue());
        entries.addAll(dfa.getAlphabet().map.entrySet());
        return entries;
    }

    //digit string mapping ranges to class ids
    public static String cMap(NFA dfa, String prefix, String lineSep) {
        var sb = new StringBuilder();
        sb.append(prefix);
        int i = 0;
        for (var it = dfa.getAlphabet().map.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            Range range = entry.getKey().asRange();
            sb.append(makeOctal(range.start));
            sb.append(makeOctal(range.end));
            sb.append(makeOctal(entry.getValue()));
            i++;
            if (i % COLUMN == 0 && it.hasNext()) {
                sb.append(lineSep);
            }
        }
        sb.append("\"");
        return sb.toString();
    }

    public static String cMapRegex(Iterable<Map.Entry<Node, Integer>> entries) {
        var sb = new StringBuilder();
        for (var it = entries.iterator(); it.hasNext(); ) {
            var entry = it.next();
            sb.append("\"");
            sb.append(UnicodeUtils.escapeString(entry.getKey().toString()));
            sb.append("\"");
            if (it.hasNext()) {
                sb.append(", ");
            }
        }
        return sb.toString();
    }

    public static String idList(LexerGenerator gen) {
        var sb = new StringBuilder();
        for (var state : gen.dfa.it()) {
            sb.append(gen.idArr[state.id]);
            if (state.id <= gen.dfa.lastState - 1) {
                sb.append(",");
                if (state.id > 0 && state.id % COLUMN == 0) {
                    sb.append("\n            ");
                }
            }
        }
        return sb.toString();
    }

    public static String nameList(LexerGenerator gen) {
        var sb = new StringBuilder();
        int i = 0;
        for (var entry : gen.tokens) {
            if (i > 0) {
                sb.append(",");
                if (i % COLUMN == 0) {
                    sb.append("\n");
                }
            }
            sb.append("\"").append(entry.getKey().name).append("\"");
            i++;
        }
        return sb.toString();
    }

    //number of octal values emitted for all transitions
    public static int transLength(NFA dfa) {
        int len = 0;
        for (var state : dfa.it()) {
            List<Transition> list = state.transitions;
            len += list == null || list.isEmpty() ? 1 : 1 + 2 * list.size();
        }
        return len;
    }

    //one unquoted octal chunk per dfa state
    public static List<String> transChunks(NFA dfa) {
        var chunks = new ArrayList<String>();
        for (var state : dfa.it()) {
            var sb = new StringBuilder();
            List<Transition> list = state.transitions;
            if (list == null || list.isEmpty()) {
                sb.append(makeOctal(0));
            } else {
                sb.append(makeOctal(list.size()));
                for (var tr : list) {
                    sb.append(makeOctal(tr.input));
                    sb.append(makeOctal(tr.target.id));
                }
            }
            chunks.add(sb.toString());
        }
        return chunks;
    }
}
