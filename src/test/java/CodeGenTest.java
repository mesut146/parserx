import mesut.parserx.gen.Lang;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.lldfa.ParserGen;
import mesut.parserx.gen.lr.LrCodeGen;
import mesut.parserx.gen.lr.LrType;
import mesut.parserx.nodes.Tree;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

//structural and compile checks for generated java/c++ output
public class CodeGenTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    Tree tree(String path) throws IOException {
        return Tree.makeTree(new File(path));
    }

    File dir(String name) throws IOException {
        return temp.newFolder(name);
    }

    String read(File dir, String name) throws IOException {
        return Files.readString(new File(dir, name).toPath());
    }

    @Test
    public void llJavaCalcStructureAndCompile() throws Exception {
        var dir = dir("ll-java-calc");
        var tree = tree("examples/calc.g");
        tree.options.outDir = dir.getAbsolutePath();
        ParserGen.genLl(tree, Lang.JAVA);

        var ast = read(dir, "Ast.java");
        Assert.assertTrue(ast.contains("public static class Node{"));
        Assert.assertTrue(ast.contains("public Node parent;"));
        Assert.assertTrue(ast.contains("public static class E extends Node{"));
        Assert.assertTrue(ast.contains("public static class Alt1 extends Node{"));
        Assert.assertTrue(ast.contains("E holder;"));
        Assert.assertTrue(ast.contains("public int which;"));
        Assert.assertTrue(ast.contains("public E E;"));
        Assert.assertTrue(ast.contains("public Token POW;"));

        var parser = read(dir, "Parser.java");
        Assert.assertTrue(parser.contains("public int decide(int ruleIndex)"));
        Assert.assertTrue(parser.contains("public Ast.E E()"));
        Assert.assertTrue(parser.contains("Ast.E.Alt1 alt1 = new Ast.E.Alt1();"));
        Assert.assertTrue(parser.contains("alt1.holder = res;"));
        Assert.assertTrue(parser.contains("alt1.parent = res;"));
        Assert.assertTrue(parser.contains("alt1.E.parent = alt1;"));
        Assert.assertTrue(parser.contains("alt1.E2.parent = alt1;"));
        Assert.assertTrue(parser.contains("res.which = 1;"));

        compileJava(dir);
    }

    @Test
    public void llCppCalcStructureAndCompile() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var dir = dir("ll-cpp-calc");
        var tree = tree("examples/calc.g");
        tree.options.outDir = dir.getAbsolutePath();
        ParserGen.genLl(tree, Lang.CPP);

        var ast = read(dir, "Ast.h");
        Assert.assertTrue(ast.contains("class Node{"));
        Assert.assertTrue(ast.contains("Node* parent = nullptr;"));
        Assert.assertTrue(ast.contains("class E : public Node{"));
        Assert.assertTrue(ast.contains("class Alt1;"));
        Assert.assertTrue(ast.contains("class Alt1 : public Node{"));
        Assert.assertTrue(ast.contains("Alt1* alt1;"));
        Assert.assertTrue(ast.contains("int which;"));
        Assert.assertTrue(ast.contains("Ast::E* holder;"));
        //member named like its own class is legalized
        Assert.assertTrue(ast.contains("E* E_;"));

        var parser = read(dir, "Parser.cpp");
        Assert.assertTrue(parser.contains("int Parser::decide(int ruleIndex)"));
        Assert.assertTrue(parser.contains("Ast::E::Alt1* alt1 = new Ast::E::Alt1();"));
        Assert.assertTrue(parser.contains("alt1->holder = res;"));
        Assert.assertTrue(parser.contains("alt1->parent = res;"));
        Assert.assertTrue(parser.contains("res->alt1 = alt1;"));
        Assert.assertTrue(parser.contains("res->which = 1;"));
        Assert.assertTrue(parser.contains("alt1->E_ = arg;"));
        Assert.assertTrue(parser.contains("alt1->E_->parent = alt1;"));
        Assert.assertTrue(parser.contains("alt1->E2->parent = alt1;"));
        Assert.assertTrue(parser.contains("alt1->POW = ts.consume(Tokens::POW, \"POW\");"));

        compileCpp(dir);
    }

    @Test
    public void llCppGreedyLoopsCompile() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var dir = dir("ll-cpp-greedy");
        var tree = tree("src/test/resources/lldfa/greedy-loop.g");
        tree.options.outDir = dir.getAbsolutePath();
        ParserGen.genLl(tree, Lang.CPP);
        var parser = read(dir, "Parser.cpp");
        Assert.assertTrue(parser.contains("ts.mark()"));
        Assert.assertTrue(parser.contains("ts.reset("));
        Assert.assertTrue(parser.contains("greedyMarks"));
        compileCpp(dir);
    }

    @Test
    public void llCppNamespaceAndCompile() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var dir = dir("ll-cpp-ns");
        var tree = tree("examples/calc.g");
        tree.options.outDir = dir.getAbsolutePath();
        tree.options.namespace = "myns";
        ParserGen.genLl(tree, Lang.CPP);

        for (var name : new String[]{"Ast.h", "Parser.h", "Parser.cpp", "Lexer.h"}) {
            var text = read(dir, name);
            Assert.assertTrue(name + " should open namespace", text.contains("namespace myns {"));
            Assert.assertTrue(name + " should close namespace", text.contains("}"));
        }
        compileCpp(dir);
    }

    @Test
    public void llJavaParentPointersRuntime() throws Exception {
        var dir = dir("ll-java-parents");
        var grammar = new File(dir, "parents.g");
        Files.writeString(grammar.toPath(),
                "token{\n" +
                "  a: \"a\";\n" +
                "  b: \"b\";\n" +
                "}\n" +
                "E: A B;\n" +
                "A: a;\n" +
                "B: b;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        ParserGen.genLl(tree, Lang.JAVA);

        var runner = new File(dir, "ParentCheck.java");
        Files.writeString(runner.toPath(),
                "public class ParentCheck {\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    Lexer l = new Lexer(new java.io.StringReader(\"ab\"));\n" +
                "    Parser p = new Parser(l);\n" +
                "    Ast.E root = p.E();\n" +
                "    if (root.parent != null) throw new AssertionError(\"root parent must be null\");\n" +
                "    if (root.A.parent != root) throw new AssertionError(\"A parent mismatch\");\n" +
                "    if (root.B.parent != root) throw new AssertionError(\"B parent mismatch\");\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "ParentCheck");
    }

    @Test
    public void llJavaListParentPointers() throws Exception {
        var dir = dir("ll-java-list-parents");
        var grammar = new File(dir, "list.g");
        Files.writeString(grammar.toPath(),
                "token{\n" +
                "  a: \"a\";\n" +
                "}\n" +
                "E: A*;\n" +
                "A: a;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        ParserGen.genLl(tree, Lang.JAVA);
        var parser = read(dir, "Parser.java");
        Assert.assertTrue(parser.contains("Ast.A parentNode1 = A();"));
        Assert.assertTrue(parser.contains("parentNode1.parent = res;"));
        Assert.assertTrue(parser.contains(".add(parentNode1);"));
        compileJava(dir);
    }

    @Test
    public void llExamplesCompileJava() throws Exception {
        for (var example : new String[]{"examples/calc.g", "examples/calc2.g", "examples/json.g"}) {
            var name = new File(example).getName().replace(".g", "");
            var dir = dir("ll-java-" + name);
            var tree = tree(example);
            tree.options.outDir = dir.getAbsolutePath();
            ParserGen.genLl(tree, Lang.JAVA);
            Assert.assertTrue(example + " parser output", new File(dir, "Parser.java").exists());
            Assert.assertTrue(example + " ast output", new File(dir, "Ast.java").exists());
            compileJava(dir);
        }
    }

    @Test
    public void llExamplesCompileCpp() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        for (var example : new String[]{"examples/calc.g", "examples/calc2.g", "examples/json.g"}) {
            var name = new File(example).getName().replace(".g", "");
            var dir = dir("ll-cpp-" + name);
            var tree = tree(example);
            tree.options.outDir = dir.getAbsolutePath();
            ParserGen.genLl(tree, Lang.CPP);
            Assert.assertTrue(example + " parser output", new File(dir, "Parser.cpp").exists());
            Assert.assertTrue(example + " ast output", new File(dir, "Ast.h").exists());
            compileCpp(dir);
        }
    }

    @Test
    public void lrCalcCompilesJava() throws Exception {
        var javaDir = dir("lr-java-calc");
        var javaTree = tree("examples/calc.g");
        javaTree.options.outDir = javaDir.getAbsolutePath();
        new LrCodeGen(javaTree, LrType.LALR1).gen();
        var javaParser = read(javaDir, "Parser.java");
        Assert.assertTrue(javaParser.contains("class Parser"));
        Assert.assertTrue(javaParser.contains("static String[] names ="));
        compileJava(javaDir);
    }

    @Test
    public void lrCalcCompilesCpp() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var cppDir = dir("lr-cpp-calc");
        var cppTree = tree("examples/calc.g");
        cppTree.options.outDir = cppDir.getAbsolutePath();
        new LrCodeGen(cppTree, LrType.LALR1, Lang.CPP).gen();
        var cppParser = read(cppDir, "Parser.cpp");
        Assert.assertTrue(cppParser.contains("void Parser::initTable()"));
        Assert.assertTrue(cppParser.contains("rule_names[]"));
        compileCpp(cppDir);
    }

    @Test
    public void lexerCompilesJava() throws Exception {
        var javaDir = dir("lexer-java-calc");
        var javaTree = tree("examples/calc.g");
        javaTree.options.outDir = javaDir.getAbsolutePath();
        LexerGenerator.gen(javaTree, Lang.JAVA);
        var javaLexer = read(javaDir, "Lexer.java");
        Assert.assertTrue(javaLexer.contains("static String cMapPacked"));
        Assert.assertTrue(javaLexer.contains("static String trans_packed"));
        compileJava(javaDir);
    }

    @Test
    public void lexerCompilesCpp() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var cppDir = dir("lexer-cpp-calc");
        var cppTree = tree("examples/calc.g");
        cppTree.options.outDir = cppDir.getAbsolutePath();
        LexerGenerator.gen(cppTree, Lang.CPP);
        var cppLexer = read(cppDir, "Lexer.h");
        Assert.assertTrue(cppLexer.contains("cMapPacked"));
        Assert.assertTrue(cppLexer.contains("trans_packed"));
        Assert.assertTrue(cppLexer.contains("class Lexer"));
        compileCpp(cppDir);
    }

    static void compileJava(File dir) throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        Assume.assumeNotNull(compiler);
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var fileManager = compiler.getStandardFileManager(diagnostics, null, null)) {
            var files = dir.listFiles((d, name) -> name.endsWith(".java"));
            Assert.assertNotNull(files);
            Arrays.sort(files, Comparator.comparing(File::getName));
            var units = fileManager.getJavaFileObjectsFromFiles(Arrays.asList(files));
            var out = new File(dir, "out");
            Assert.assertTrue(out.mkdirs() || out.isDirectory());
            var options = List.of(
                    "-d", out.getAbsolutePath(),
                    "-proc:none", "-nowarn"
            );
            var task = compiler.getTask(null, fileManager, diagnostics, options, null, units);
            if (!task.call()) {
                throw new AssertionError("generated java failed to compile:\n" + diagnostics);
            }
        }
    }

    static void runJava(File dir, String mainClass) throws Exception {
        var out = new File(dir, "out");
        try (var cl = new URLClassLoader(new URL[]{out.toURI().toURL()})) {
            var cls = cl.loadClass(mainClass);
            var method = cls.getDeclaredMethod("main", String[].class);
            try {
                method.invoke(null, (Object) new String[0]);
            } catch (InvocationTargetException e) {
                var cause = e.getCause();
                if (cause instanceof Exception) throw (Exception) cause;
                throw e;
            }
        }
    }

    static boolean hasGpp() {
        try {
            var p = new ProcessBuilder("g++", "--version").redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    static void compileCpp(File dir) throws Exception {
        var files = dir.listFiles((d, name) -> name.endsWith(".cpp"));
        Assert.assertNotNull(files);
        Assert.assertTrue("no generated cpp files in " + dir, files.length > 0);
        Arrays.sort(files, Comparator.comparing(File::getName));
        var cmd = new ArrayList<String>();
        cmd.add("g++");
        cmd.add("-std=c++17");
        cmd.add("-fsyntax-only");
        for (var file : files) {
            cmd.add(file.getName());
        }
        var builder = new ProcessBuilder(cmd);
        builder.directory(dir);
        builder.redirectErrorStream(true);
        var process = builder.start();
        var output = new String(process.getInputStream().readAllBytes());
        int code = process.waitFor();
        if (code != 0) {
            throw new AssertionError("generated cpp failed to compile (" + dir + "):\n" + output);
        }
    }
}
