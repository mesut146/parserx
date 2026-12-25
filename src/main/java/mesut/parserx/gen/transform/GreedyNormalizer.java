package mesut.parserx.gen.transform;

import mesut.parserx.gen.AstInfo;
import mesut.parserx.gen.FirstSet;
import mesut.parserx.gen.Helper;
import mesut.parserx.nodes.*;
import mesut.parserx.utils.CountingMap2;
import mesut.parserx.utils.Debug;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class GreedyNormalizer extends Transformer {
    Tree tree;
    boolean modified;
    FactorPuller puller;
    CountingMap2<RuleDecl, Name> factorCount = new CountingMap2<>();
    int ruleCount = 0;
    boolean splitLoops = true;

    public GreedyNormalizer(Tree tree) {
        this(tree, true);
    }

    public GreedyNormalizer(Tree tree, boolean splitLoops) {
        super(tree);
        this.tree = tree;
        this.puller = new FactorPuller(tree);
        this.splitLoops = splitLoops;
    }

    public static TailInfo hasGreedyTail(Node node, final Set<Name> first, Tree tree) {
        if (node.isName() && node.asName().isToken) {
            return null;
        }
        if (node instanceof Factored) return null;
        if (node.isName() && first.contains(node.asName())) return null;
        var visitor = new GreedyVisitor(first, tree, node);
        return node.accept(visitor, null);
    }

    public void normalize() {
        for (int i = 0; i < tree.rules.size(); i++) {
            var decl = tree.rules.get(i);
            modified = false;
            curRule = decl;
            decl.rhs = decl.rhs.accept(this, null);
            if (modified) {
                i = -1;
            }
        }
        flattenAll();
        liftAlternatives();
    }

    void flattenAll() {
        for (var decl : tree.rules) {
            decl.rhs = flatten(decl.rhs);
        }
    }

    Node flatten(Node node) {
        if (node.isSequence()) {
            var seq = node.asSequence();
            var list = new ArrayList<Node>();
            boolean changed = false;
            for (var ch : seq) {
                var f = flatten(ch);
                if (f.isSequence()) {
                    list.addAll(f.asSequence().list);
                    changed = true;
                } else {
                    list.add(f);
                    if (f != ch) changed = true;
                }
            }
            if (!changed) return seq;
            var out = new Sequence(list);
            out.astInfo = seq.astInfo.copy();
            out.label = seq.label;
            out.action = seq.action;
            out.assocLeft = seq.assocLeft;
            out.assocRight = seq.assocRight;
            return out;
        }
        if (node.isOr()) {
            var or = node.asOr();
            var list = new ArrayList<Node>();
            boolean changed = false;
            for (var ch : or) {
                var f = flatten(ch);
                list.add(f);
                if (f != ch) changed = true;
            }
            if (!changed) return or;
            var out = new Or(list);
            out.astInfo = or.astInfo.copy();
            out.label = or.label;
            out.action = or.action;
            return out;
        }
        if (node.isGroup()) {
            var inner = flatten(node.asGroup().node);
            if (inner == node.asGroup().node) return node;
            var out = new Group(inner);
            out.astInfo = node.astInfo.copy();
            out.label = node.label;
            out.action = node.action;
            return out;
        }
        return node;
    }

    //the LL backend builds decisions from top-level rule alternatives. expand
    //greedy groups produced inside sequences into top-level alternatives while
    //preserving the original ast info on every branch.
    public void liftAlternatives() {
        for (var decl : tree.rules) {
            if (!hasGreedyGroup(decl.rhs)) continue;
            var alts = expandAlternatives(decl.rhs, decl);
            if (alts.size() > 1) {
                decl.rhs = new Or(alts);
            } else {
                decl.rhs = alts.get(0);
            }
        }
    }

    boolean hasGreedyGroup(Node node) {
        if (node.isGroup()) {
            return node.asGroup().node.isOr() || hasGreedyGroup(node.asGroup().node);
        }
        if (node.isSequence()) {
            for (var ch : node.asSequence()) {
                if (hasGreedyGroup(ch)) return true;
            }
        } else if (node.isOr()) {
            for (var ch : node.asOr()) {
                if (hasGreedyGroup(ch)) return true;
            }
        } else if (node.isRegex()) {
            return hasGreedyGroup(node.asRegex().node);
        }
        return false;
    }

    List<Node> expandAlternatives(Node node, RuleDecl decl) {
        var res = new ArrayList<Node>();
        if (node.isGroup()) {
            if (node.asGroup().node.isOr()) {
                var or = node.asGroup().node.asOr();
                for (var ch : or) {
                    for (var exp : expandAlternatives(ch, decl)) {
                        res.add(exp);
                    }
                }
                return res;
            }
            for (var exp : expandAlternatives(node.asGroup().node, decl)) {
                res.add(exp);
            }
            if (res.size() > 1) return res;
            var g = new Group(res.get(0));
            g.astInfo = node.astInfo.copy();
            g.label = node.label;
            g.action = node.action;
            res.clear();
            res.add(g);
            return res;
        }
        if (node.isOr()) {
            for (var ch : node.asOr()) {
                res.addAll(expandAlternatives(ch, decl));
            }
            return res;
        }
        if (node.isSequence()) {
            if (!hasGreedyGroup(node)) {
                res.add(node);
                return res;
            }
            List<List<Node>> combos = new ArrayList<>();
            combos.add(new ArrayList<>());
            for (var ch : node.asSequence()) {
                var chAlts = expandAlternatives(ch, decl);
                var next = new ArrayList<List<Node>>();
                for (var combo : combos) {
                    for (var alt : chAlts) {
                        var row = new ArrayList<>(combo);
                        if (alt.isSequence()) {
                            for (var sub : alt.asSequence()) {
                                row.add(sub.copy());
                            }
                        } else {
                            row.add(alt.copy());
                        }
                        next.add(row);
                    }
                }
                combos = next;
            }
            for (var combo : combos) {
                var seq = new Sequence(combo);
                seq.astInfo = node.astInfo.copy();
                seq.label = node.label;
                seq.action = node.action;
                seq.assocLeft = node.asSequence().assocLeft;
                seq.assocRight = node.asSequence().assocRight;
                res.add(seq);
            }
            return res;
        }
        if (node.isRegex()) {
            var regex = node.asRegex();
            var inner = expandAlternatives(regex.node, decl);
            if (inner.size() == 1 && inner.get(0) == regex.node) {
                res.add(node);
                return res;
            }
            var out = new Regex(new Group(Or.make(inner)), regex.type);
            out.astInfo = node.astInfo.copy();
            out.label = node.label;
            out.action = node.action;
            res.add(out);
            return res;
        }
        res.add(node);
        return res;
    }

    public String factorName(Name sym) {
        return sym.name + "f" + factorCount.get(curRule, sym);
    }

    @Override
    public Node visitSequence(Sequence seq, Void arg) {
        for (int i = 0; i < seq.size(); i++) {
            if (i == seq.size() - 1) break;

            Node a = seq.get(i).copy();
            Node b = seq.get(i + 1).copy();
            if (a instanceof Factored) continue;
            TailInfo sym = hasGreedyTail(a, FirstSet.firstSet(b, tree), tree);
            if (sym == null) continue;
            if (Debug.greedy) {
                System.out.println("greediness in " + curRule.ref);
                System.out.println(seq);
            }
            //a loop that can consume the next element: split with a right recursive rule
            if (a.isStar() || a.isPlus()) {
                if (!splitLoops) {
                    //existing LL writers handle direct greedy loops at runtime
                    continue;
                }
                modified = true;
                return splitLoop(seq, i, a, b);
            }
            modified = true;

            sym.list.add(sym.sym);
            Node cur = a;
            List<FactorPuller.PullInfo> infos = new ArrayList<>();
            List<Node> factors = new ArrayList<>();
            for (Node node : sym.list) {
                if (node.isOptional() || node.isStar()) {
                    continue;
                }
                FactorPuller.PullInfo info;
                Node f = node.copy();
                var oldInfo = f.astInfo;
                f.astInfo = new AstInfo();
                f.astInfo.isFactor = true;
                f.astInfo.isLocal = true;
                f.astInfo.nodeType = oldInfo.nodeType;
                if (node.isPlus()) {
                    f.astInfo.varName = factorName(f.asRegex().node.asName());
                    //info = factor2.pull(cur.copy(), f.asRegex());
                    throw new RuntimeException("greedy loop");
                } else {
                    f.astInfo.varName = factorName(f.asName());
                    info = cur.copy().accept(puller, f.asName());
                }
                factors.add(f);
                infos.add(info);
                cur = info.one;
            }
            if (Debug.greedy) {
                System.out.println("sym=" + sym.sym);
                System.out.println("factors=" + factors);
            }
            List<Node> ors = new ArrayList<>();
            List<Node> fs = new ArrayList<>();
            for (int k = 0; k < factors.size(); k++) {
                var info = infos.get(k);
                Node f = factors.get(k);
                if (info.zero != null) {
                    List<Node> s = new ArrayList<>(fs);
                    if (k == factors.size() - 1) {
                        s.add(f);
                        s.add(info.one);
                        s.add(b.copy());
                        ors.add(new Sequence(s));
                        List<Node> s2 = new ArrayList<>(fs);
                        s2.add(info.zero);
                        s2.add(b.copy());
                        ors.add(new Sequence(s2));
                        break;
                    } else {
                        s.add(info.zero);
                        s.add(b.copy());
                        ors.add(new Sequence(s));
                    }
                }
                fs.add(f);
            }
            if (ors.isEmpty()) {
                //puller found no split, leave this pair as is
                modified = false;
                continue;
            }
            List<Node> res = new ArrayList<>(seq.list);
            res.remove(i + 1);
            res.set(i, new Group(Or.make(ors)));
            if (Debug.greedy) System.out.println("res=" + res);
            var out = new Sequence(res);
            out.astInfo = seq.astInfo.copy();
            out.assocLeft = seq.assocLeft;
            out.assocRight = seq.assocRight;
            return out;
        }
        return seq;
    }

    //X* rest = R with R: X R | rest
    //X+ rest = X R with R: X R | rest
    //rest is the whole suffix so that the decision of R sees the full continuation
    Node splitLoop(Sequence seq, int i, Node loop, Node follower) {
        Node body = loop.asRegex().node.copy();
        var restList = new ArrayList<Node>();
        for (int k = i + 1; k < seq.size(); k++) {
            restList.add(seq.get(k).copy());
        }
        var rest = Sequence.make(restList);

        String name;
        do {
            name = curRule.baseName() + "_greedy" + ruleCount++;
        } while (tree.getRule(name) != null);
        var rec = new Name(name);
        var rule = new RuleDecl(name, Or.make(new Sequence(body.copy(), rec.copy()), rest.copy()));
        tree.addRuleBelow(rule, curRule);

        var res = new ArrayList<Node>();
        for (int k = 0; k < i; k++) {
            res.add(seq.get(k));
        }
        if (loop.isPlus()) {
            res.add(body.copy());
        }
        res.add(rec.copy());
        return Sequence.make(res);
    }

    public static class TailInfo {
        public Name sym;
        public List<Node> list = new ArrayList<>();
        List<Node> loopTail = new ArrayList<>();
    }

    private static class GreedyVisitor extends BaseVisitor<TailInfo, Void> {
        private final Set<Name> first;
        private final Tree tree;
        private final Node node;
        private final Set<Name> visited = new HashSet<>();
        boolean foundLoop;

        public GreedyVisitor(Set<Name> first, Tree tree, Node node) {
            this.first = first;
            this.tree = tree;
            this.node = node;
            foundLoop = false;
        }

        @Override
        public TailInfo visitName(Name name, Void arg) {
            if (first.contains(name)) {
                var info = new TailInfo();
                info.sym = name.copy();
                return info;
            }
            if (name.isRule()) {
                //prevent infinite recursion on cyclic rules
                if (!visited.add(name)) return null;
                var res = tree.getRule(name).rhs.accept(this, arg);
                visited.remove(name);
                return res;
            }
            return null;
        }

        @Override
        public TailInfo visitSequence(Sequence seq, Void arg) {
            if (seq.size() == 1) return seq.get(0).accept(this, arg);
            /*if (foundLoop) {
                loopTail.addAll(seq.list);
                return null;//?
            }*/
            var a = seq.first();
            var b = Helper.dropFirst(seq);
            var info = b.accept(this, arg);
            if (info != null) {
                info.list.add(0, a.copy());
                return info;
            }
            if (FirstSet.canBeEmpty(b, tree)) {
                //EpsilonSplitter.trimInfo(b,tree);
                return a.accept(this, arg);
            } else {
                return null;
            }
        }

        @Override
        public TailInfo visitGroup(Group group, Void arg) {
            return group.node.accept(this, arg);
        }

        @Override
        public TailInfo visitRegex(Regex regex, Void arg) {
            if (regex.isOptional() || regex.isStar() || regex.isPlus()) {
                var sym = FactorHelper.common(first, FirstSet.firstSet(regex.node, tree), tree);
                if (sym == null) return null;
                if (regex.isStar() || regex.isPlus()) {
                    foundLoop = true;
                    //throw new RuntimeException("greedy loop in " + node + " la=" + sym);
                }
                var info = new TailInfo();
                info.sym = sym.copy();
                return info;
            }
            return regex.node.accept(this, arg);
        }

        @Override
        public TailInfo visitOr(Or or, Void arg) {
            if (!FirstSet.canBeEmpty(or, tree)) {
                return null;
            }
            for (Node ch : or) {
                var res = ch.accept(this, arg);
                if (res != null) {
                    return res;
                }
            }
            return null;
        }
    }
}
