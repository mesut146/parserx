package mesut.parserx.gen.lr;

import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.Tree;

import java.util.*;

//IELR(1): compute the minimal LR(1) automaton.
//starts from the canonical LR(1) automaton, merges isocores like LALR(1) and then
//splits a state back only when the merged lookaheads produce a conflict that none
//of its canonical LR(1) isocores has. The result has LR(1) power with LALR(1)-like
//state counts, so grammars don't have to be rewritten for LALR(1).
public class IelrMinimizer {
    final LrDFAGen gen;
    final Tree tree;
    final TreeInfo treeInfo;
    final List<LrItemSet> states;
    //state id -> class id
    int[] classOf;
    List<List<LrItemSet>> classes;

    public IelrMinimizer(LrDFAGen gen) {
        this.gen = gen;
        this.tree = gen.tree;
        this.treeInfo = gen.treeInfo;
        this.states = gen.itemSets;
    }

    public void minimize() {
        initClasses();
        while (step()) {
            //refine until stable
        }
        apply();
    }

    void initClasses() {
        classOf = new int[states.size()];
        classes = new ArrayList<>();
        var map = new HashMap<String, Integer>();
        for (int i = 0; i < states.size(); i++) {
            var key = coreKey(states.get(i));
            var id = map.get(key);
            if (id == null) {
                id = classes.size();
                map.put(key, id);
                classes.add(new ArrayList<>());
            }
            classes.get(id).add(states.get(i));
            classOf[i] = id;
        }
    }

    //kernel without lookaheads identifies an LR(0) core
    //rule index is not unique (the synthetic start rule shares index 0), so use ref + alt
    String coreKey(LrItemSet set) {
        var list = new ArrayList<String>();
        for (var item : set.kernel) {
            list.add(item.rule.ref + "#" + item.rule.which + ":" + item.dotPos);
        }
        Collections.sort(list);
        return String.join(",", list);
    }

    boolean step() {
        for (int id = 0; id < classes.size(); id++) {
            var members = classes.get(id);
            if (members.size() < 2) continue;
            if (isInconsistent(members)) {
                split(id, this::successorSignature);
                return true;
            }
            var merged = merge(members);
            if (isInadequate(members, merged)) {
                int finalId = id;
                split(id, m -> actionSignature(m, merged, classes.get(finalId)));
                return true;
            }
        }
        return false;
    }

    void split(int id, java.util.function.Function<LrItemSet, String> signature) {
        var members = classes.get(id);
        var groups = new LinkedHashMap<String, List<LrItemSet>>();
        for (var member : members) {
            groups.computeIfAbsent(signature.apply(member), k -> new ArrayList<>()).add(member);
        }
        if (groups.size() < 2) return;
        var first = true;
        for (var group : groups.values()) {
            int newId;
            if (first) {
                newId = id;
                classes.set(id, new ArrayList<>());
                first = false;
            } else {
                newId = classes.size();
                classes.add(new ArrayList<>());
            }
            classes.get(newId).addAll(group);
            for (var member : group) {
                classOf[member.stateId] = newId;
            }
        }
    }

    LrItemSet merge(List<LrItemSet> members) {
        var res = new LrItemSet(treeInfo, gen.type);
        var first = members.get(0);
        for (var item : first.kernel) {
            var newItem = new LrItem(item.rule, item.dotPos, treeInfo.nextItemId());
            for (var member : members) {
                for (var old : member.kernel) {
                    if (old.isSame(item)) {
                        newItem.lookAhead.addAll(old.lookAhead);
                    }
                }
            }
            res.addCore(newItem);
        }
        res.closure();
        return res;
    }

    //successors of all members must be in the same class, otherwise the merged state is ambiguous
    boolean isInconsistent(List<LrItemSet> members) {
        for (var tr : members.get(0).transitions) {
            int target = -1;
            for (var member : members) {
                var t = gen.getTargetSet(member, tr.symbol);
                if (t == null) continue;
                var c = classOf[t.stateId];
                if (target == -1) {
                    target = c;
                } else if (target != c) {
                    return true;
                }
            }
        }
        return false;
    }

    String successorSignature(LrItemSet set) {
        var list = new ArrayList<String>();
        for (var tr : set.transitions) {
            list.add(tr.symbol + ">" + classOf[tr.target.stateId]);
        }
        Collections.sort(list);
        return String.join(";", list);
    }

    Set<Name> tokens(List<LrItemSet> members, LrItemSet merged) {
        var res = new TreeSet<Name>();
        for (var tr : members.get(0).transitions) {
            if (tr.symbol.isToken) res.add(tr.symbol);
        }
        for (var item : merged.all) {
            if (item.isReduce(tree)) res.addAll(item.lookAhead);
        }
        return res;
    }

    Set<String> memberActions(LrItemSet set, Name token) {
        var acts = new TreeSet<String>();
        for (var tr : set.transitions) {
            if (tr.symbol.equals(token)) acts.add("S" + classOf[tr.target.stateId]);
        }
        for (var item : set.all) {
            if (item.isReduce(tree) && item.lookAhead.contains(token)) acts.add("R" + item.rule.index);
        }
        return acts;
    }

    Set<String> mergedActions(LrItemSet representative, LrItemSet merged, Name token) {
        var acts = new TreeSet<String>();
        for (var tr : representative.transitions) {
            if (tr.symbol.equals(token)) acts.add("S" + classOf[tr.target.stateId]);
        }
        for (var item : merged.all) {
            if (item.isReduce(tree) && item.lookAhead.contains(token)) acts.add("R" + item.rule.index);
        }
        return acts;
    }

    //true if a conflict of merged state does not exist in any of its isocores
    boolean isInadequate(List<LrItemSet> members, LrItemSet merged) {
        for (var token : tokens(members, merged)) {
            var mergedActs = mergedActions(members.get(0), merged, token);
            if (mergedActs.size() < 2) continue;
            boolean genuine = false;
            for (var member : members) {
                if (memberActions(member, token).containsAll(mergedActs)) {
                    genuine = true;
                    break;
                }
            }
            if (!genuine) return true;
        }
        return false;
    }

    String actionSignature(LrItemSet member, LrItemSet merged, List<LrItemSet> members) {
        var sb = new StringBuilder();
        for (var token : tokens(members, merged)) {
            sb.append(token).append("=");
            sb.append(memberActions(member, token));
            sb.append(";");
        }
        return sb.toString();
    }

    void apply() {
        //renumber classes in order of first appearance so state 0 is the initial state
        int[] newId = new int[classes.size()];
        Arrays.fill(newId, -1);
        int count = 0;
        for (var state : states) {
            int c = classOf[state.stateId];
            if (newId[c] == -1) {
                newId[c] = count++;
            }
        }
        var result = new LrItemSet[count];
        for (int c = 0; c < classes.size(); c++) {
            if (newId[c] == -1) continue;
            var merged = merge(classes.get(c));
            merged.stateId = newId[c];
            result[newId[c]] = merged;
        }
        //transitions point to merged states
        for (var state : states) {
            var from = result[newId[classOf[state.stateId]]];
            for (var tr : state.transitions) {
                var to = result[newId[classOf[tr.target.stateId]]];
                from.addTransition(tr.symbol, to);
            }
        }
        gen.itemSets = new ArrayList<>(Arrays.asList(result));
        gen.lastId = count - 1;
        gen.acc = result[newId[classOf[gen.acc.stateId]]];
    }
}
