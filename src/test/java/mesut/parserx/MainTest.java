package mesut.parserx;

import mesut.parserx.gen.Lang;
import mesut.parserx.nodes.Tree;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

public class MainTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void parsesAllOptions() {
        var opts = Main.parseOptions(new String[]{
                "-lldfa",
                "-input", "in.g",
                "-output", "out-dir",
                "-pkg", "my.pkg",
                "-namespace", "myns",
                "-lexerClass", "MyLexer",
                "-lexerFunc", "scan",
                "-tokenClass", "MyToken",
                "-parserClass", "MyParser",
                "-astClass", "MyAst",
                "-lang", "cpp",
                "-llk", "3",
                "-strict",
                "-dot",
                "-dump",
                "-test",
                "-optimize"
        });
        Assert.assertEquals(new File("in.g"), opts.input);
        Assert.assertEquals(new File("out-dir"), opts.output);
        Assert.assertEquals("my.pkg", opts.pkg);
        Assert.assertEquals("myns", opts.namespace);
        Assert.assertEquals("MyLexer", opts.lexerClass);
        Assert.assertEquals("scan", opts.lexerFunc);
        Assert.assertEquals("MyToken", opts.tokenClass);
        Assert.assertEquals("MyParser", opts.parserClass);
        Assert.assertEquals("MyAst", opts.astClass);
        Assert.assertEquals(Lang.CPP, opts.lang);
        Assert.assertTrue(opts.strict);
        Assert.assertTrue(opts.hasDot);
        Assert.assertTrue(opts.dump);
        Assert.assertTrue(opts.isTest);
        Assert.assertTrue(opts.optimize);
        Assert.assertEquals(Integer.valueOf(3), opts.llk);
    }

    @Test
    public void aliasAndLastArgumentInput() {
        var opts = Main.parseOptions(new String[]{
                "-lalr1", "-in", "grammar.g", "-out", "gen", "-package", "pkg"
        });
        Assert.assertEquals(new File("grammar.g"), opts.input);
        Assert.assertEquals(new File("gen"), opts.output);
        Assert.assertEquals("pkg", opts.pkg);
        Assert.assertEquals(Lang.JAVA, opts.lang);

        var last = Main.parseOptions(new String[]{"-lldfa", "-out", "gen", "grammar.g"});
        Assert.assertEquals(new File("grammar.g"), last.input);
        Assert.assertEquals(new File("gen"), last.output);
    }

    @Test
    public void missingOptionValueFails() {
        for (var opt : Main.valueOptions) {
            try {
                Main.parseOptions(new String[]{"-lldfa", opt});
                Assert.fail("expected missing value error for " + opt);
            } catch (IllegalArgumentException e) {
                Assert.assertTrue(e.getMessage().contains(opt));
            }
        }
    }

    @Test
    public void applyOptionsToTree() {
        var opts = Main.parseOptions(new String[]{
                "-lldfa", "-in", "in.g",
                "-namespace", "ns",
                "-lexerClass", "L",
                "-lexerFunc", "f",
                "-tokenClass", "T",
                "-parserClass", "P",
                "-astClass", "A",
                "-llk", "2",
                "-strict"
        });
        var tree = new Tree();
        opts.apply(tree, new File("default-out"));
        Assert.assertEquals(new File("default-out").getAbsolutePath(), tree.options.outDir);
        Assert.assertEquals("ns", tree.options.namespace);
        Assert.assertEquals("L", tree.options.lexerClass);
        Assert.assertEquals("f", tree.options.lexerFunction);
        Assert.assertEquals("T", tree.options.tokenClass);
        Assert.assertEquals("P", tree.options.parserClass);
        Assert.assertEquals("A", tree.options.astClass);
        Assert.assertTrue(tree.options.strict);
        Assert.assertEquals(2, tree.options.maxLookahead);

        var explicit = Main.parseOptions(new String[]{"-lldfa", "-in", "in.g", "-out", "explicit-out"});
        explicit.apply(tree, new File("default-out"));
        Assert.assertEquals(new File("explicit-out").getAbsolutePath(), tree.options.outDir);
    }

    @Test
    public void commandListIncludesOptimize() {
        Assert.assertTrue(Main.cmds.contains("-optimize"));
        Assert.assertTrue(Main.cmds.contains("-rdp"));
        Assert.assertTrue(Main.usageStr.contains("-optimize"));
        Assert.assertTrue(Main.usageStr.contains("-rdp"));
        Assert.assertTrue(Main.usageStr.contains("-strict"));
        Assert.assertTrue(Main.usageStr.contains("-namespace"));
    }

    @Test
    public void rdpCommandGeneratesParser() throws Exception {
        var input = new File("examples/calc.g");
        Assert.assertTrue("missing input grammar: " + input.getAbsolutePath(), input.exists());
        var out = temp.newFolder("rdp-out");
        Main.main(new String[]{"-rdp", "-in", input.getPath(), "-out", out.getAbsolutePath()});
        Assert.assertTrue(new File(out, "Parser.java").exists());
        Assert.assertTrue(new File(out, "Ast.java").exists());
    }

    @Test
    public void optimizeCommandWritesDfa() throws Exception {
        var input = new File("examples/regex/simple.dfa");
        Assert.assertTrue("missing input grammar: " + input.getAbsolutePath(), input.exists());
        var output = new File(temp.getRoot(), "optimized.dfa");
        Main.main(new String[]{"-optimize", "-out", output.getPath(), input.getPath()});
        Assert.assertTrue("optimize should write output", output.exists());
        Assert.assertTrue("optimize output must not be empty", output.length() > 0);
    }
}
