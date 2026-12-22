package mesut.parserx.gen.lr;

import mesut.parserx.gen.TreeInfo;
import mesut.parserx.gen.ItemSetBase;
import mesut.parserx.gen.ParserUtils;
import mesut.parserx.gen.lldfa.ItemSet;
import mesut.parserx.gen.lldfa.GroupHoister;
import mesut.parserx.gen.transform.LrUtils;
import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.RuleDecl;
import mesut.parserx.nodes.Sequence;
import mesut.parserx.nodes.Tree;
import mesut.parserx.utils.Debug;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.*;

//lr table generator
public class LrDFAGen {
    public static String startName = "%start";
    public Tree tree;
    public RuleDecl start;
    public TreeInfo treeInfo;
    public LrType type;
    public LrItemSet acc;
    public int lastId = -1;
    public List<LrItemSet> itemSets = new ArrayList<>();
    LrItem first;
    ConflictResolver conflictResolver;
    Queue<LrItemSet> queue = new LinkedList<>();//itemsets
    //core key -> states, avoids scanning all states for every goto
    Map<String, List<LrItemSet>> coreIndex = new HashMap<>();

    public LrDFAGen(Tree tree, LrType type) {
        this.tree = tree;
        this.type = type;
    }

    public void makeStart() {
        if (tree.start == null) {
            throw new RuntimeException("no start rule is declared");
        }
        start = new RuleDecl(startName, new Sequence(tree.start));
        //tree.addRule(start);
    }

    public void writeTableDot(PrintWriter writer) {
        DotWriter.table(writer, this, false);
    }

    public void writeDot(PrintWriter dotWriter) {
        DotWriter.writeDot(this, dotWriter);
    }

    public void checkAndReport() {
        conflictResolver = new ConflictResolver(this);
        conflictResolver.checkAndReport();
    }

    void prepare() {
        tree.prepare();
        new GroupHoister(tree).normalize();
        LrUtils.epsilon_ref(tree);
        //LrUtils.epsilon_duplicate(tree);
        LrUtils.plus(tree, true);

        makeStart();
        treeInfo = TreeInfo.make(tree);

        first = new LrItem(start, 0, treeInfo.nextItemId());
        first.lookAhead.add(ParserUtils.EOF);
        first.first = true;
    }

    public void writeGrammar() {
        String out = tree.options.outDir == null ? tree.file.getParent() : tree.options.outDir;
        writeGrammar(new File(out, Utils.noext(tree.file.getName(), "-final.g")));
    }

    public void writeGrammar(File file) {
        try {
            Debug.printRuleIndex = true;
            Utils.write(tree.toString(), file);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public LrItemSet makeSet(LrItem item) {
        LrItemSet set = new LrItemSet(treeInfo, type);
        set.addCore(item);
        addSet(set);
        return set;
    }

    public void addSet(LrItemSet set) {
        set.stateId = ++lastId;
        itemSets.add(set);
        coreIndex.computeIfAbsent(coreKey(set), k -> new ArrayList<>()).add(set);
    }

    //kernel without lookaheads identifies an LR(0) core
    //rule index is not unique (the synthetic start rule shares index 0), so use ref + alt
    public static String coreKey(Collection<LrItem> items) {
        var list = new ArrayList<String>();
        for (var item : items) {
            list.add(item.rule.ref + "#" + item.rule.which + ":" + item.dotPos);
        }
        Collections.sort(list);
        return String.join(",", list);
    }

    public static String coreKey(LrItemSet set) {
        return coreKey(set.kernel);
    }

    public void generate() {
        prepare();
        writeGrammar();

        var requested = type;
        if (requested == LrType.IELR) {
            //build canonical lr(1) first, then minimize
            type = LrType.LR1;
        }
        var firstSet = makeSet(first);
        queue.add(firstSet);

        while (!queue.isEmpty()) {
            var curSet = queue.poll();
            if (Debug.lr) System.out.println("set=" + curSet.stateId);
            curSet.closure();
            Map<Name, List<LrItem>> map = new HashMap<>();
            for (var item : curSet.all) {
                if (item.isEpsilon() || item.dotPos == item.rhs.size()) {
                    continue;
                }
                var node = item.getNode(item.dotPos);
                var symbol = ItemSet.sym(node);
                var targetItem = new LrItem(item, item.dotPos + 1, treeInfo.nextItemId());
                map.computeIfAbsent(symbol, s -> new ArrayList<>()).add(targetItem);
                //below without epsilon
//                for (int i = item.dotPos; i < item.rhs.size(); i++) {
//                    if (i > item.dotPos && !FirstSet.canBeEmpty(item.getNode(i - 1), tree)) break;
//                    var node = item.getNode(i);
//                    var symbol = ItemSet.sym(node);
//                    var targetItem = new LrItem(item, i + 1);
//                    map.computeIfAbsent(symbol, s -> new ArrayList<>()).add(targetItem);
//                }
            }
            makeTrans(curSet, map);
        }
        acc = getTargetSet(firstSet, tree.start);
        type = requested;
        if (requested == LrType.IELR) {
            new IelrMinimizer(this).minimize();
        }
        if (tree.options.dump) {
            try {
                File table = Utils.noext(tree, "-table.dot");
                writeTableDot(new PrintWriter(new FileWriter(table)));
                Utils.runDot(table);

                File dot2 = Utils.noext(tree, ".dot");
                writeDot(new PrintWriter(new FileWriter(dot2)));
                Utils.runDot(dot2);

                File dumpFile = Utils.noext(tree, ".dump");
                DotWriter.dump(this, new PrintWriter(new FileWriter(dumpFile)));
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
    }

    public LrItemSet getTargetSet(LrItemSet from, Name symbol) {
        for (LrTransition tr : from.transitions) {
            if (tr.symbol.equals(symbol)) {
                return tr.target;
            }
        }
        return null;
    }

    void makeTrans(LrItemSet curSet, Map<Name, List<LrItem>> map) {
        for (var e : map.entrySet()) {
            var sym = e.getKey();
            var list = e.getValue();
            LrItemSet targetSet;

            var sim = findSimilar(new ArrayList<>(list));
            if (sim == null) {
                targetSet = new LrItemSet(treeInfo, type);
                targetSet.setCore(list);
                addSet(targetSet);
                if (!queue.contains(targetSet)) {
                    queue.add(targetSet);
                }
            } else {
                if (type == LrType.LALR1) {
                    //merge lookaheads
                    for (var it : list) {
                        sim.update(it);
                    }
                }
                targetSet = sim;
            }
            curSet.addTransition(sym, targetSet);
        }
    }


    LrItemSet findSimilar(List<LrItem> target) {
        var candidates = coreIndex.get(coreKey(target));
        if (candidates == null) return null;
        ItemSetBase.sort(target);
        for (var set : candidates) {
            if (target.size() != set.kernel.size()) continue;
            var other = new ArrayList<>(set.kernel);
            ItemSetBase.sort(other);
            var same = true;
            for (int i = 0; i < target.size(); i++) {
                var c = type == LrType.LR1 && target.get(i).equals(other.get(i)) ||
                        type != LrType.LR1 && target.get(i).isSame(other.get(i));
                if (!c) {
                    same = false;
                    break;
                }
            }
            if (same) return set;
        }
        return null;
    }

    void doMerge(LrItem item, LrItemSet set) {
        if (Debug.lr) System.out.println("lalr merged " + set.stateId);
        for (LrItem old : set.all) {
            if (old.isSame(item) && !old.equals(item)) {
                //if my la is subset of old one don't do anything
                Set<Name> la = new HashSet<>(old.lookAhead);
                la.retainAll(item.lookAhead);
                if (la.size() == item.lookAhead.size()) {
                    //no need to
                } else {
                    old.lookAhead.addAll(item.lookAhead);
                    set.all.clear();
                    set.closure();
                    doTrans(set, new HashSet<LrItemSet>());
                }
                break;
            }
        }
    }

    //trace transitions and merge la
    void doTrans(LrItemSet set, Set<LrItemSet> done) {
        if (done.contains(set)) return;
        done.add(set);
        for (int i = 0; i < set.all.size(); i++) {
            var item = set.all.get(i);
            for (var e : item.getSyms(tree)) {
                var target = getTargetSet(set, ItemSet.sym(e.getKey()));
                if (target == null) continue;
                var newItem = new LrItem(item, e.getValue() + 1, treeInfo.nextItemId());
                for (var kernel : target.kernel) {
                    if (kernel.isSame(newItem)) {
                        kernel.lookAhead.addAll(item.lookAhead);
                        target.all.clear();
                        target.closure();
                        doTrans(target, done);
                        break;
                    }
                }
                //doMerge(newItem, target);
            }
        }
    }


}
