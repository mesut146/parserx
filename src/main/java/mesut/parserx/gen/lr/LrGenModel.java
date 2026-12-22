package mesut.parserx.gen.lr;

import mesut.parserx.gen.IdMap;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.ParserUtils;
import mesut.parserx.nodes.RuleDecl;
import mesut.parserx.utils.UnicodeUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

//backend neutral data model for table driven lr parser generation
public class LrGenModel {
    public final LrDFAGen gen;
    public final IdMap idMap;
    public final TreeSet<RuleDecl> ruleSet = new TreeSet<>(Comparator.comparingInt(rd -> rd.index));

    public LrGenModel(LrDFAGen gen, IdMap idMap) {
        this.gen = gen;
        this.idMap = idMap;
        for (var list : gen.treeInfo.ruleMap.values()) {
            ruleSet.addAll(list);
        }
    }

    public String names() {
        var sb = new StringBuilder();
        int i = 0;
        for (var rd : ruleSet) {
            if (i > 0) sb.append(", ");
            sb.append('"');
            if (rd.transformInfo != null) {
                sb.append(rd.transformInfo.orgName);
            } else {
                sb.append(rd.getName());
            }
            sb.append('"');
            i++;
        }
        return sb.toString();
    }

    public List<Integer> ruleIds() {
        var list = new ArrayList<Integer>();
        for (var decl : ruleSet) {
            list.add(idMap.getId(decl.ref));
        }
        return list;
    }

    public List<Integer> rhsSizes() {
        var list = new ArrayList<Integer>();
        for (var decl : ruleSet) {
            list.add(LrItem.isEpsilon(decl) ? 0 : decl.rhs.asSequence().size());
        }
        return list;
    }

    public List<Integer> altMap() {
        var list = new ArrayList<Integer>();
        for (var decl : ruleSet) {
            if (decl.which.isEmpty() || (decl.transformInfo != null && (decl.transformInfo.isOpt || decl.transformInfo.isStar || decl.transformInfo.isPlus))) {
                list.add(0);
            } else {
                list.add(decl.which.get());
            }
        }
        return list;
    }

    public int[] isPlusPacked() {
        var arr = new boolean[ruleSet.size()];
        int i = 0;
        for (var rd : ruleSet) {
            arr[i] = rd.transformInfo != null && rd.transformInfo.isPlus && rd.rhs.isSequence() && rd.rhs.asSequence().size() == 2;
            i++;
        }
        return LexerGenerator.makeIntArr(arr);
    }

    public int[] isStarPacked() {
        var arr = new boolean[ruleSet.size()];
        int i = 0;
        for (var rd : ruleSet) {
            arr[i] = rd.transformInfo != null && rd.transformInfo.isStar && rd.rhs.asSequence().get(0).isName();
            i++;
        }
        return mesut.parserx.gen.lexer.LexerGenerator.makeIntArr(arr);
    }

    //state table as a flat list: state count, symbol count, accept, then per state shifts/reduces
    public List<Integer> tableData() {
        var data = new ArrayList<Integer>();
        data.add(gen.lastId + 1);
        data.add(idMap.lastId + 1);

        data.add(gen.acc.stateId);
        data.add(1);
        for (var item : gen.acc.kernel) {
            if (item.isReduce(gen.tree) && item.rule.ref.equals(gen.start.ref) && item.lookAhead.contains(ParserUtils.EOF)) {
                data.add(idMap.getId(ParserUtils.EOF));
                break;
            }
        }

        for (var set : gen.itemSets) {
            List<? extends LrTransition> shifts = set.transitions;
            data.add(shifts.size());
            for (var tr : shifts) {
                data.add(idMap.getId(tr.symbol));
                data.add(tr.target.stateId);
            }
            var list = set.getReduce();
            int count = list.size();
            if (gen.acc == set) {
                count--;
            }
            data.add(count);
            for (var reduce : list) {
                if (reduce.rule.ref.equals(gen.start.ref)) {
                    continue;
                }
                data.add(reduce.rule.index);
                data.add(reduce.lookAhead.size());
                for (var sym : reduce.lookAhead) {
                    data.add(idMap.getId(sym));
                }
            }
        }
        return data;
    }

    //table packed into java string literal contents (unicode escaped)
    public String tablePacked() {
        var sb = new StringBuilder();
        sb.append("\"");
        for (var value : tableData()) {
            sb.append(pack(value));
        }
        sb.append("\"");
        return sb.toString();
    }

    public static String pack(int i) {
        if (i < 0) {
            return "-" + UnicodeUtils.escapeUnicode(-i);
        }
        return UnicodeUtils.escapeUnicode(i);
    }
}
