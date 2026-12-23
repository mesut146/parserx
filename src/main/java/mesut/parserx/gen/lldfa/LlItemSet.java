package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.FirstSet;
import mesut.parserx.gen.ItemSetBase;
import mesut.parserx.gen.TreeInfo;
import mesut.parserx.gen.transform.FactorHelper;
import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.Node;
import mesut.parserx.nodes.Tree;

import java.util.*;

public class LlItemSet extends ItemSetBase<LlItem> {
    public static boolean forceClosure = false;
    public List<LLTransition> transitions = new ArrayList<>();
    public List<LLTransition> incoming = new ArrayList<>();
    @SuppressWarnings("OptionalUsedAsFieldOrParameterType")
    public Optional<Integer> which = Optional.empty();
    Tree tree;
    TreeInfo treeInfo;
    boolean alreadyGenReduces = false;
    boolean noClosure = false;

    public LlItemSet(TreeInfo treeInfo) {
        this.treeInfo = treeInfo;
        this.tree = treeInfo.tree;
        stateId = treeInfo.nextStateId();
    }

    public void addTransition(LLTransition tr) {
        for (var old : transitions) {
            if (old.symbol.equals(tr.symbol) && old.target == tr.target) return;
        }
        transitions.add(tr);
        tr.target.incoming.add(tr);
    }

    public void addTransition(Node sym, LlItemSet target) {
        addTransition(new LLTransition(this, target, sym));
    }

    public boolean hasFinal() {
        for (var it : all) {
            if (it.isFinalReduce(tree)) return true;
        }
        return false;
    }

    void collectReduceItems(LlItem it, List<LlItem> list) {
        if (!it.isReduce(tree)) return;
        //is there any transition with my reduce symbol
        for (var gt : it.gotoSet) {
            for (var gti : gt.all) {
                for (int i = gti.dotPos; i < gti.rhs.size(); i++) {
                    if (i > gti.dotPos && !FirstSet.canBeEmpty(gti.getNode(i - 1), tree)) break;
                    if (gti.getNode(i).isEpsilon()) continue;
                    var sym = ItemSetBase.sym(gti.getNode(i));
                    if (!sym.equals(it.rule.ref)) continue;
                    int newPos = gti.getNode(i).isStar() ? i : i + 1;
                    var target = new LlItem(gti, newPos, treeInfo.nextItemId());
                    //target.advanced = gti.getNode(i).isStar();
                    //target.gotoSet2.add(gt);
                    if (!list.contains(target)) {
                        list.add(target);
                        collectReduceItems(target, list);
                    }
                }
            }
        }
    }

    public List<LlItem> collectReduceItems() {
        List<LlItem> res = new ArrayList<>();
        for (var it : kernel) {
            collectReduceItems(it, res);
        }
        return res;
    }

    //LL closure is selective: it only expands items that can take part in factoring
    //and also collects reduce items; this differs from LR closure intentionally.
    public void closure() {
        if (noClosure) return;
        if (!alreadyGenReduces) {
            addAll(collectReduceItems());
        }
        alreadyGenReduces = true;
        for (var item : kernel) {
            closure(item);
        }
        for (var it : all) {
            if (it.dotPos == 0) {
                it.gotoSet.add(this);
            }
        }
    }

    boolean common(Name s1, Name s2) {
        var a = treeInfo.firstTokens(s1, tree);
        if (a.isEmpty()) return false;
        var b = treeInfo.firstTokens(s2, tree);
        if (b.isEmpty()) return false;
        for (var tok : a) {
            if (b.contains(tok)) return true;
        }
        return false;
    }

    boolean isFactor(LlItem item, int i, boolean checkConsecutive) {
        if (item.inFactor) return true;
        var node = item.getNode(i);
        if (node.isEpsilon()) return false;
        var sym = ItemSetBase.sym(node);
        if (checkConsecutive) {
            //check two consecutive syms have common
            for (int j = item.dotPos; j < item.rhs.size(); j++) {
                if (i == j) continue;
                if (j > item.dotPos && !FirstSet.canBeEmpty(item.getNode(j - 1), tree)) break;
                var next = item.getNode(j);
                if (next.isEpsilon()) continue;
                if (common(sym, ItemSetBase.sym(next))) {
                    return true;
                }
            }
        }
        //check dot sym and any other sym have common
        for (var it : all) {
            if (it == item) continue;
            for (var s : it.getSyms(tree)) {
                if (s.getKey().isEpsilon()) continue;
                if (ItemSetBase.sym(s.getKey()).equals(sym)) {
                    return true;
                }
            }
        }
        return false;
    }

    List<Name> symbols() {
        var res = new LinkedHashSet<Name>();
        for (var item : all) {
            for (int i = item.dotPos; i < item.rhs.size(); i++) {
                if (i > item.dotPos && !FirstSet.canBeEmpty(item.getNode(i - 1), tree)) break;
                var node = item.getNode(i);
                if (node.isEpsilon()) continue;
                res.add(ItemSetBase.sym(node));
            }
        }
        return new ArrayList<>(res);
    }

    public void closure(LlItem item) {
        if (forceClosure) {
            for (int i = item.dotPos; i < item.rhs.size(); i++) {
                if (i > item.dotPos && !FirstSet.canBeEmpty(item.getNode(i - 1), tree)) break;
                var node = item.getNode(i);
                if (node.isEpsilon()) continue;
                var sym = ItemSetBase.sym(node);
                if (sym.isToken) continue;
                item.closured[i] = true;
                closure(sym, i, item);
            }
        } else {
            //if dot sym have common factor ,closure is forced to reveal factor
            var syms = symbols();
            for (int i = item.dotPos; i < item.rhs.size(); i++) {
                if (i > item.dotPos && !FirstSet.canBeEmpty(item.getNode(i - 1), tree)) break;
                var node = item.getNode(i);
                if (node.isEpsilon()) continue;
                var sym = ItemSetBase.sym(node);
                if (sym.isToken) continue;
                //check two consecutive syms have common
                for (int j = item.dotPos; j < item.rhs.size(); j++) {
                    if (i == j) continue;
                    if (j > item.dotPos && !FirstSet.canBeEmpty(item.getNode(j - 1), tree)) break;
                    var next = item.getNode(j);
                    if (next.isEpsilon()) continue;
                    if (common(sym, ItemSetBase.sym(next))) {
                        item.closured[i] = true;
                        closure(sym, i, item);
                        break;
                    }
                }
                if (item.closured[i]) continue;
                //check dot sym and any other sym have common (including repeated rule symbols across items)
                for (var s2 : syms) {
                    if (s2 == sym) continue;
                    if (common(sym, s2)) {
                        item.closured[i] = true;
                        closure(sym, i, item);
                        break;
                    }
                }
            }
        }

    }

    private void closure(Name sym, int pos, LlItem sender) {
        var laList = sender.follow(tree, pos);
        for (var decl : treeInfo.ruleMap.get(sym)) {
            var newItem = new LlItem(decl, 0, treeInfo.nextItemId());
            newItem.inFactor = true;
            if (sender.firstParents.isEmpty()) {
                newItem.firstParents.add(sender);
            } else {
                newItem.firstParents = sender.firstParents;
            }
            newItem.lookAhead.addAll(laList);
            newItem.parents.add(sender);
            addOrUpdate(newItem);
        }
    }

    void addOrUpdate(LlItem item) {
        if (!update(item)) {
            all.add(item);
            closure(item);
        }
    }

    public boolean update(LlItem item) {
        for (var prev : all) {
            if (!prev.isSame(item)) continue;
            prev.lookAhead.addAll(item.lookAhead);
            prev.firstParents.addAll(item.firstParents);
            prev.inFactor = prev.inFactor || item.inFactor;
            prev.ids.addAll(item.ids);
            prev.parents.addAll(item.parents);
            prev.prev.addAll(item.prev);
            prev.gotoSet.addAll(item.gotoSet);
            prev.getSyms(tree).forEach(e -> e.getKey().astInfo.isFactor = true);
            return true;
        }
        return false;
    }
}