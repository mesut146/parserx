package mesut.parserx.dfa;

import mesut.parserx.nodes.*;

import java.util.*;

public class Minimization {

    //merge transitions and inputs so that it's easier to write graph
    public static NFA combineAlphabet(NFA dfa) {
        var resAlphabet = new Alphabet();
        var res = new NFA(dfa.lastState);
        var tree = new Tree();
        tree.alphabet = resAlphabet;
        res.tree = tree;
        res.init(dfa.initialState.id);
        for (var state : dfa.it()) {
            //target -> symbol
            Map<State, List<Node>> map = new HashMap<>();
            if (!state.transitions.isEmpty()) {
                for (var tr : state.transitions) {
                    var nodes = map.computeIfAbsent(tr.target, k -> new ArrayList<>());
                    if (tr.epsilon) {
                        nodes.add(new Epsilon());
                    } else {
                        nodes.add(dfa.getAlphabet().getRegex(tr.input));
                    }
                }
                for (var target : map.keySet()) {
                    var nodes = map.get(target);//optimize()
                    var bracket = new Bracket();
                    List<Node> or = new ArrayList<>();
                    for (var node : nodes) {
                        if (node.isRange()) {
                            bracket.add(node.asRange());
                        } else {
                            or.add(node);
                        }
                    }
                    if (bracket.list.size() > 0) {
                        or.add(bracket);
                    }
                    var node = Or.make(or);
                    int id2;
                    if (resAlphabet.map.containsKey(node)) {
                        id2 = resAlphabet.getId(node);
                    } else {
                        id2 = resAlphabet.addRegex(node);
                    }
                    res.addTransition(state, target, id2);
                }
            }
            if (state.accepting) {
                res.setAccepting(state.id, true);
            }
        }
        return res;
    }

    //https://en.wikipedia.org/wiki/DFA_minimization
    public static void removeUnreachable(NFA dfa) {
        var reachable_states = new StateSet();
        var new_states = new StateSet();
        for (var mode : dfa.modes.values()) {
            reachable_states.addState(mode);
            new_states.addState(mode);
        }

        do {
            var temp = new StateSet();
            for (var q : new_states) {
                for (var tr : q.transitions) {
                    temp.addState(tr.target);
                }
            }
            new_states = sub(temp, reachable_states);
            reachable_states.addAll(new_states);
        } while (!new_states.states.isEmpty());

        for (var state : dfa.it()) {
            if (!reachable_states.contains(state)) {
                //remove all transitions from dead state
                state.transitions.clear();
                state.accepting = false;
            }
        }
    }

    //remove dead(non-final and no outgoing transitions)
    public static void removeDead(NFA dfa) {
        for (var state : dfa.it()) {
            if (state.accepting) continue;
            var dead = true;
            for (var tr : state.transitions) {
                //looping has no contribution
                if (tr.target.id == state.id) continue;
                dead = false;
                break;
            }
            if (dead) {
                state.transitions.clear();
                //todo incomings
            }
        }
    }

    //difference set
    static StateSet sub(StateSet s1, StateSet s2) {
        var set = new StateSet();
        for (var state : s1) {
            if (!s2.contains(state)) {
                set.addState(state);
            }
        }
        return set;
    }

    //split states into accepting and non-accepting set
    static List<StateSet> group(NFA dfa) {
        var list = new ArrayList<StateSet>();
        var noacc = new StateSet();
        var whichMap = new HashMap<String, HashMap<Integer, StateSet>>();
        for (var state : dfa.it()) {
            if (dfa.isDead(state)) continue;
            if (!state.accepting) {
                noacc.addState(state);
                continue;
            }
            var map = whichMap.computeIfAbsent(state.name, k -> new HashMap<>());
            if (map.containsKey(state.which)) {
                map.get(state.which).addState(state);
            } else {
                var set = new StateSet();
                list.add(set);
                set.addState(state);
                map.put(state.which, set);
            }
            //token name -> finals
            //var nameMap = new HashMap<String, StateSet>();
            //var name = state.name;
//            if (nameMap.containsKey(name)) {
//                //group same token states
//                nameMap.get(name).addState(state);
//            }
//            else {
//                //each final state represents different token, so they can't be merged
//                var acc = new StateSet();
//                acc.addState(state);
//                nameMap.put(name, acc);
//                list.add(acc);
//            }
        }
        list.add(noacc);
        return list;
    }

    public static NFA optimize(NFA dfa) {
        return Hopcroft(dfa);
    }

    static NFA merge(NFA dfa, List<StateSet> groups) {
        for (var state : dfa.it()) {
            var found = groups.stream().anyMatch(g -> g.contains(state));
            if (!found) {
                throw new RuntimeException("not found: " + state);
            }
        }
        var res = new NFA(dfa.lastState + 1);
        res.init(dfa.initialState.id);
        res.tree = dfa.tree;
        //todo res.modes = dfa.modes;
        //state -> target
        var map = new HashMap<State, State>();
        //make target states for groups
        for (var group : groups) {
            if (group.states.isEmpty()) continue;
            var iterator = group.iterator();
            var first = iterator.next();
            var target = res.getState(first.id);
            map.put(first, target);
            while (iterator.hasNext()) {
                map.put(iterator.next(), target);
            }
        }
        //merge all groups
        for (var state : dfa.it()) {
            if (dfa.isDead(state)) continue;
            var target = map.get(state);
            for (var tr : state.transitions) {
                var s1 = res.getState(target.id);
                var s2 = map.containsKey(tr.target) ? res.getState(map.get(tr.target).id) : res.getState(tr.target.id);
                res.addTransition(s1, s2, tr.input);
            }
            if (state.accepting) {
                res.setAccepting(state.id, true);
            }
            //set names
            if (state.name == null) continue;
            var targetState = res.getState(target.id);
            var names2 = targetState.name;
            //todo names

            if (targetState.name == null) {
                targetState.name = state.name;
            } else {
                if (!names2.equals(state.name)) {
                    targetState.name = state.name;
                }
            }
        }
        return res;
    }

    //is distinguishable
    //both have to make same tr for same inputs
    static boolean dist(State q1, State q2, List<StateSet> groups, NFA nfa) {
        for (int c : nfa.getAlphabet().map.values()) {
            var t1 = nfa.getTarget(q1, c);
            var t2 = nfa.getTarget(q2, c);
            if (t1 == null || t2 == null) continue;
            //t1 t2 must be in same group
            for (var group : groups) {
                if (group.contains(t1) && !group.contains(t2) || group.contains(t2) && !group.contains(t1)) {
                    return true;
                }
            }
        }
        return false;
    }

    //hopcroft dfa minimization
    public static NFA Hopcroft(NFA dfa) {
        //reachable states, mode states are roots too
        var reachable = new LinkedHashSet<State>();
        var queue = new ArrayDeque<State>();
        reachable.add(dfa.initialState);
        queue.add(dfa.initialState);
        for (var mode : dfa.modes.values()) {
            if (reachable.add(mode)) {
                queue.add(mode);
            }
        }
        while (!queue.isEmpty()) {
            var state = queue.poll();
            for (var tr : state.transitions) {
                if (tr.epsilon) continue;
                if (reachable.add(tr.target)) {
                    queue.add(tr.target);
                }
            }
        }
        var states = new ArrayList<>(reachable);
        int n = states.size();
        int[] index = new int[dfa.lastState + 1];
        Arrays.fill(index, -1);
        for (int i = 0; i < n; i++) {
            index[states.get(i).id] = i;
        }
        //virtual dead state for missing transitions
        int dead = n;

        var alphabet = new TreeSet<Integer>();
        for (var state : states) {
            for (var tr : state.transitions) {
                if (!tr.epsilon) alphabet.add(tr.input);
            }
        }
        var symbols = new ArrayList<>(alphabet);
        int symbolCount = symbols.size();

        //missing transition goes to dead
        int[][] trans = new int[n + 1][symbolCount];
        for (var row : trans) {
            Arrays.fill(row, dead);
        }
        for (int i = 0; i < n; i++) {
            for (var tr : states.get(i).transitions) {
                if (tr.epsilon) continue;
                int c = Collections.binarySearch(symbols, tr.input);
                trans[i][c] = index[tr.target.id];
            }
        }

        //initial partitions: accepting states by token, rest together
        int[] block = new int[n + 1];
        var blockIds = new HashMap<String, Integer>();
        var blocks = new ArrayList<Block>();
        for (int i = 0; i <= n; i++) {
            String key;
            if (i == dead) {
                key = "N";
            } else {
                var state = states.get(i);
                key = state.accepting ? "A:" + state.name + "#" + state.which : "N";
            }
            var id = blockIds.get(key);
            if (id == null) {
                id = blocks.size();
                blockIds.put(key, id);
                blocks.add(new Block());
            }
            block[i] = id;
            blocks.get(id).add(i);
        }

        //worklist of (block, symbol)
        var work = new ArrayDeque<Long>();
        var inWork = new ArrayList<boolean[]>();
        for (int b = 0; b < blocks.size(); b++) {
            inWork.add(new boolean[symbolCount]);
        }
        for (int b = 0; b < blocks.size(); b++) {
            for (int c = 0; c < symbolCount; c++) {
                addWork(work, inWork, b, c);
            }
        }
        var inX = new boolean[n + 1];
        while (!work.isEmpty()) {
            long pair = work.poll();
            int a = (int) (pair >>> 32);
            int c = (int) pair;
            inWork.get(a)[c] = false;

            //states that reach a with c
            for (int i = 0; i <= n; i++) {
                inX[i] = block[trans[i][c]] == a;
            }
            for (int y = 0; y < blocks.size(); y++) {
                var set = blocks.get(y);
                int interCount = 0;
                for (int k = 0; k < set.size; k++) {
                    if (inX[set.arr[k]]) interCount++;
                }
                int diffCount = set.size - interCount;
                if (interCount == 0 || diffCount == 0) continue;
                //split y
                var newSet = new Block();
                int i1 = 0;
                int i2 = 0;
                for (int k = 0; k < set.size; k++) {
                    int s = set.arr[k];
                    if (inX[s]) {
                        set.arr[i1++] = s;
                    } else {
                        newSet.add(s);
                        i2++;
                    }
                }
                set.size = interCount;
                int newBlock = blocks.size();
                blocks.add(newSet);
                for (int k = 0; k < i2; k++) {
                    block[newSet.arr[k]] = newBlock;
                }
                inWork.add(new boolean[symbolCount]);
                for (int c2 = 0; c2 < symbolCount; c2++) {
                    if (inWork.get(y)[c2]) {
                        addWork(work, inWork, newBlock, c2);
                    } else {
                        addWork(work, inWork, interCount <= diffCount ? y : newBlock, c2);
                    }
                }
            }
        }

        //build merged dfa
        var res = new NFA(dfa.lastState + 1, dfa.tree);
        for (int b = 0; b < blocks.size(); b++) {
            State rep = null;
            var set = blocks.get(b);
            for (int k = 0; k < set.size; k++) {
                if (set.arr[k] == dead) continue;
                rep = states.get(set.arr[k]);
                break;
            }
            if (rep == null) continue;
            var state = res.getState(b);
            if (rep.accepting) {
                state.accepting = true;
                state.name = rep.name;
                state.which = rep.which;
                state.decl = rep.decl;
                state.isSkip = rep.isSkip;
            }
        }
        res.init(block[index[dfa.initialState.id]]);
        for (var mode : dfa.modes.entrySet()) {
            res.modes.put(mode.getKey(), res.getState(block[index[mode.getValue().id]]));
        }
        for (int i = 0; i < n; i++) {
            var state = states.get(i);
            for (var tr : state.transitions) {
                if (tr.epsilon) continue;
                int c = Collections.binarySearch(symbols, tr.input);
                int to = block[trans[i][c]];
                if (to == block[dead]) continue;
                res.addTransition(res.getState(block[i]), res.getState(to), tr.input);
            }
        }
        return res;
    }

    //growable int set used for partitions
    static class Block {
        int[] arr = new int[8];
        int size;

        void add(int value) {
            if (size == arr.length) {
                arr = Arrays.copyOf(arr, size * 2);
            }
            arr[size++] = value;
        }
    }

    static void addWork(Deque<Long> work, List<boolean[]> inWork, int block, int symbol) {
        var queued = inWork.get(block);
        if (queued[symbol]) return;
        queued[symbol] = true;
        work.add(((long) block << 32) | symbol);
    }

    //minimize lastState by removing dead states and shifting others to new places
    void shrink(NFA dfa) {
        //todo
    }
}
