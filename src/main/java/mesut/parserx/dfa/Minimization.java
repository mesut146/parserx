package mesut.parserx.dfa;


import java.util.*;

public class Minimization {

    public static NFA optimize(NFA dfa) {
        return Hopcroft(dfa);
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

}
