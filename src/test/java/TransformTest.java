import common.Env;
import mesut.parserx.gen.ast.AstGen;
import mesut.parserx.gen.lldfa.GroupHoister;
import mesut.parserx.gen.transform.*;
import mesut.parserx.nodes.BaseVisitor;
import mesut.parserx.nodes.Name;
import mesut.parserx.nodes.Node;
import mesut.parserx.nodes.Regex;
import mesut.parserx.nodes.Tree;
import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;

public class TransformTest {

    void trimRest(Tree tree, String rule) {
        var usages = Optimizer.UsageCollector.collect(tree.getRule(rule).rhs, tree);
        tree.rules.removeIf(name -> !usages.contains(name.ref));
    }

    mesut.parserx.nodes.RuleDecl byBaseName(Tree tree, String name) {
        return tree.rules.stream().filter(r -> r.baseName().equals(name)).findFirst().orElse(null);
    }

    boolean hasOptionalOrStar(Node node) {
        var found = new boolean[]{false};
        node.accept(new BaseVisitor<Void, Void>() {
            @Override
            public Void visitRegex(Regex regex, Void arg) {
                if (regex.isOptional() || regex.isStar()) {
                    found[0] = true;
                }
                regex.node.accept(this, arg);
                return null;
            }
        }, null);
        return found[0];
    }

    @Test
    public void ebnf() throws Exception {
        Tree tree = Env.tree("ebnf.g");
        new GroupHoister(tree).normalize();
        LrUtils.epsilon_ref(tree);
        LrUtils.plus(tree, true);

        Assert.assertNotNull(tree.getRule("c_plus"));
        Assert.assertTrue(tree.getRule("c_plus").transformInfo.isPlus);
        Assert.assertNotNull(tree.getRule("a_opt"));
        Assert.assertTrue(tree.getRule("a_opt").transformInfo.isOpt);
        Assert.assertNotNull(tree.getRule("b_star"));
        Assert.assertTrue(tree.getRule("b_star").transformInfo.isStar);
        Assert.assertNotNull(tree.getRule("Ag1"));
        Assert.assertEquals("d e", tree.getRule("Ag1").rhs.toString());
        Assert.assertNotNull(tree.getRule("Ag2"));
        Assert.assertEquals("a | b", tree.getRule("Ag2").rhs.toString());
    }

    @Test
    public void factor() throws IOException {
        var tree = Env.tree("factor/single.g");
        new AstGen(tree).gen();
        var puller = new FactorPuller(tree);
        var res = new Name("A").accept(puller, new Name("a", true));

        Assert.assertNotNull(res.zero);
        Assert.assertNotNull(res.one);
        Assert.assertEquals("A_no_a", res.zero.toString());
        Assert.assertEquals("A_arg(Token a)", res.one.toString());

        Assert.assertNotNull(byBaseName(tree, "A_no_a"));
        var one = byBaseName(tree, "A_arg");
        Assert.assertNotNull(one);
        Assert.assertNotNull(byBaseName(tree, "B_no_a"));
        Assert.assertNotNull(byBaseName(tree, "B_arg"));
        Assert.assertEquals(1, one.parameterList.size());
        Assert.assertEquals("a", one.parameterList.get(0).name);
        Assert.assertNotNull(one.parameterList.get(0).type);
    }

    @Test
    public void trimEpsilon() throws Exception {
        EpsilonTrimmer.suffix = "_noe";
        Tree tree = Env.tree("eps.g");
        EpsilonTrimmer.trim(tree);

        Assert.assertNotNull(tree.getRule("B1_noe"));
        Assert.assertNotNull(tree.getRule("B2_noe"));
        Assert.assertNotNull(tree.getRule("C_noe"));
        Assert.assertNotNull(tree.getRule("D_noe"));
        Assert.assertTrue(tree.toString().contains("A3: a+ b | b;"));
        for (var rule : tree.rules) {
            Assert.assertFalse("rule still has optional or star: " + rule.ref, hasOptionalOrStar(rule.rhs));
        }
    }

    @Test
    public void greedyTail() throws IOException {
        var tree = Env.tree("greedy/a.g");
        var normalizer = new GreedyNormalizer(tree);
        normalizer.normalize();

        Assert.assertTrue(tree.rules.size() > 4);
        Assert.assertNotNull(byBaseName(tree, "A_arg"));
        Assert.assertNotNull(byBaseName(tree, "A_arg_arg"));
        Assert.assertNotNull(byBaseName(tree, "A_arg_arg_no_a"));
        Assert.assertNotNull(byBaseName(tree, "A_arg_arg_arg"));

        var expanded = RegexForm.normalizeRule(tree.getRule("E"), tree);
        Assert.assertTrue(expanded.rhs.toString().contains("c_f"));
        Assert.assertTrue(expanded.rhs.toString().contains("y_f"));
    }

    @Test
    public void pred() throws IOException {
        var tree = Env.tree("lr1/calc.g");
        PrecedenceHandler.handle(tree);

        Assert.assertEquals(5, tree.rules.size());
        Assert.assertTrue(tree.getRule("E").rhs.isSequence());
        Assert.assertTrue(tree.getRule("E").rhs.toString().contains("%left"));
        Assert.assertTrue(tree.getRule("E2").rhs.toString().contains("%left"));
        Assert.assertTrue(tree.getRule("E4").rhs.toString().contains("%left"));
        Assert.assertTrue(tree.getRule("E3").rhs.isOr());
        Assert.assertTrue(tree.getRule("PRIM_E").rhs.isOr());
    }
}
