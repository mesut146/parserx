import mesut.parserx.gen.Lang;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.lldfa.ParserGen;
import mesut.parserx.gen.rdp.RdpParserGen;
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
        Assert.assertTrue("expected LL(k) loop lookahead", parser.contains("ts.peek("));
        Assert.assertFalse("LL(k) loops must not use runtime rollback", parser.contains("greedyMarks"));
        Assert.assertFalse("LL(k) loops must not use ts.mark()", parser.contains("ts.mark()"));
        compileCpp(dir);

        var fallbackDir = dir("ll-cpp-greedy-fallback");
        var fallbackTree = tree("src/test/resources/lldfa/greedy-loop.g");
        fallbackTree.options.outDir = fallbackDir.getAbsolutePath();
        fallbackTree.options.maxLookahead = 1;
        ParserGen.genLl(fallbackTree, Lang.CPP);
        var fallback = read(fallbackDir, "Parser.cpp");
        Assert.assertTrue(fallback.contains("ts.mark()"));
        Assert.assertTrue(fallback.contains("ts.reset("));
        Assert.assertTrue(fallback.contains("greedyMarks"));
        compileCpp(fallbackDir);
    }

    @Test
    public void llJavaLlKDecisionsAndLoops() throws Exception {
        var dir = dir("ll-java-llk");
        var grammar = new File(dir, "llk.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; c: \"c\"; x: \"x\"; }\n" +
                "E: a b | a c;\n" +
                "F: a* a b | a x;\n" +
                "G: a* a a b | a x;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        ParserGen.genLl(tree, Lang.JAVA);
        var parser = read(dir, "Parser.java");
        Assert.assertTrue("expected LL(2) decision", parser.contains("ts.peek(1)"));
        Assert.assertTrue("expected LL(3) loop condition", parser.contains("ts.peek(2)"));
        Assert.assertFalse("LL(k) loops must not use runtime rollback", parser.contains("greedyMarks"));
        Assert.assertFalse("LL(k) loops must not use ts.mark()", parser.contains("ts.mark()"));
        Files.writeString(new File(dir, "LlkCheck.java").toPath(),
                "public class LlkCheck {\n" +
                "  static String parse(String rule, String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    Object r = Parser.class.getDeclaredMethod(rule).invoke(p);\n" +
                "    if (p.ts.la.type != Tokens.EOF) throw new AssertionError(\"trailing tokens \" + rule + \" \" + in);\n" +
                "    return r.toString();\n" +
                "  }\n" +
                "  static void eq(String expected, String actual) {\n" +
                "    if (!expected.equals(actual)) throw new AssertionError(\"expected \" + expected + \" got \" + actual);\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    eq(\"E#1{'a', 'b'}\", parse(\"E\", \"ab\"));\n" +
                "    eq(\"E#2{'a', 'c'}\", parse(\"E\", \"ac\"));\n" +
                "    eq(\"F#1{['a'], 'a', 'b'}\", parse(\"F\", \"aab\"));\n" +
                "    eq(\"F#1{'a', 'b'}\", parse(\"F\", \"ab\"));\n" +
                "    eq(\"F#2{'a', 'x'}\", parse(\"F\", \"ax\"));\n" +
                "    eq(\"G#1{['a'], 'a', 'a', 'b'}\", parse(\"G\", \"aaab\"));\n" +
                "    eq(\"G#1{'a', 'a', 'b'}\", parse(\"G\", \"aab\"));\n" +
                "    eq(\"G#2{'a', 'x'}\", parse(\"G\", \"ax\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "LlkCheck");
    }

    @Test
    public void llJavaLlKFallbackRuntime() throws Exception {
        var dir = dir("ll-java-llk-fallback");
        var grammar = new File(dir, "fallback.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; }\n" +
                "E: a* B;\n" +
                "B: a+ b;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        ParserGen.genLl(tree, Lang.JAVA);
        var parser = read(dir, "Parser.java");
        Assert.assertTrue("unbounded greedy tail must keep runtime rollback", parser.contains("greedyMarks"));
        Assert.assertTrue(parser.contains("ts.mark()"));
        Assert.assertTrue(parser.contains("ts.reset("));
        Files.writeString(new File(dir, "FallbackCheck.java").toPath(),
                "public class FallbackCheck {\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(\"aaab\")));\n" +
                "    String s = p.E().toString();\n" +
                "    if (p.ts.la.type != Tokens.EOF) throw new AssertionError(\"trailing tokens\");\n" +
                "    if (!s.equals(\"E{['a', 'a'], B{['a'], 'b'}}\")) throw new AssertionError(s);\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "FallbackCheck");
    }

    @Test
    public void llCppLlKRuntime() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var dir = dir("ll-cpp-llk");
        var grammar = new File(dir, "llk.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; c: \"c\"; x: \"x\"; }\n" +
                "E: a b | a c;\n" +
                "F: a* a b | a x;\n" +
                "G: a* a a b | a x;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        ParserGen.genLl(tree, Lang.CPP);
        var parser = read(dir, "Parser.cpp");
        Assert.assertTrue(parser.contains("ts.peek("));
        Assert.assertFalse(parser.contains("greedyMarks"));
        runCpp(dir, "main",
                "#include \"Parser.h\"\n" +
                "#include \"Lexer.h\"\n" +
                "#include <sstream>\n" +
                "#include <stdexcept>\n" +
                "#include <string>\n" +
                "static void eq(const std::string& expected, const std::string& actual) {\n" +
                "  if (expected != actual) throw std::runtime_error(\"expected \" + expected + \" got \" + actual);\n" +
                "}\n" +
                "int main() {\n" +
                "  { std::istringstream is(\"ac\"); Lexer lexer(is); Parser parser(lexer);\n" +
                "    eq(\"E#2{'a', 'c'}\", parser.E()->toString()); }\n" +
                "  { std::istringstream is(\"aab\"); Lexer lexer(is); Parser parser(lexer);\n" +
                "    eq(\"F#1{['a'], 'a', 'b'}\", parser.F()->toString()); }\n" +
                "  { std::istringstream is(\"ax\"); Lexer lexer(is); Parser parser(lexer);\n" +
                "    eq(\"F#2{'a', 'x'}\", parser.F()->toString()); }\n" +
                "  { std::istringstream is(\"aaab\"); Lexer lexer(is); Parser parser(lexer);\n" +
                "    eq(\"G#1{['a'], 'a', 'a', 'b'}\", parser.G()->toString()); }\n" +
                "  { std::istringstream is(\"aab\"); Lexer lexer(is); Parser parser(lexer);\n" +
                "    eq(\"G#1{'a', 'a', 'b'}\", parser.G()->toString()); }\n" +
                "  return 0;\n" +
                "}\n");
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
    public void llJavaNormalizedGreedyAst() throws Exception {
        var dir = dir("ll-java-greedy-ast");
        var tree = tree("src/test/resources/greedy/a.g");
        tree.options.outDir = dir.getAbsolutePath();
        ParserGen.genLl(tree, Lang.JAVA);
        var ast = read(dir, "Ast.java");
        Assert.assertFalse("helper rules must not leak into AST", ast.contains("class A_arg"));
        var parser = read(dir, "Parser.java");
        Assert.assertTrue("expected normalized helper rule", parser.contains("A_arg"));
        Files.writeString(new File(dir, "GreedyCheck.java").toPath(),
                "public class GreedyCheck {\n" +
                "  static void eq(Object expected, Object actual) {\n" +
                "    if (!String.valueOf(expected).equals(String.valueOf(actual)))\n" +
                "      throw new AssertionError(\"expected \" + expected + \" got \" + actual);\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(\"cyaebda\")));\n" +
                "    Ast.E e = p.E();\n" +
                "    eq(\"E{A{'c', 'y', D#1{C{'a', 'e'}, 'b'}, ['d']}, 'a'}\", e);\n" +
                "    if (e.parent != null) throw new AssertionError(\"root parent\");\n" +
                "    if (e.A.parent != e) throw new AssertionError(\"A parent\");\n" +
                "    if (e.A.D.parent != e.A) throw new AssertionError(\"D parent\");\n" +
                "    if (e.A.D.alt1.parent != e.A.D || e.A.D.alt1.holder != e.A.D) throw new AssertionError(\"D alt\");\n" +
                "    if (e.A.D.alt1.C.parent != e.A.D.alt1) throw new AssertionError(\"C parent\");\n" +
                "    eq(\"c\", e.A.c.value);\n" +
                "    eq(\"y\", e.A.y.value);\n" +
                "    eq(\"a\", e.A.D.alt1.C.a.value);\n" +
                "    eq(\"e\", e.A.D.alt1.C.e.value);\n" +
                "    eq(\"b\", e.A.D.alt1.b.value);\n" +
                "    eq(\"d\", e.A.d.get(0).value);\n" +
                "    eq(\"a\", e.a.value);\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "GreedyCheck");
    }

    @Test
    public void llCppNormalizedGreedyAst() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var dir = dir("ll-cpp-greedy-ast");
        var tree = tree("src/test/resources/lldfa/greedy-opt2.g");
        tree.options.outDir = dir.getAbsolutePath();
        ParserGen.genLl(tree, Lang.CPP);
        Assert.assertFalse("helper rules must not leak into AST", read(dir, "Ast.h").contains("A_arg"));
        runCpp(dir, "main",
                "#include \"Parser.h\"\n" +
                "#include \"Lexer.h\"\n" +
                "#include <sstream>\n" +
                "#include <stdexcept>\n" +
                "#include <string>\n" +
                "static void eq(const std::string& expected, const std::string& actual) {\n" +
                "  if (expected != actual) throw std::runtime_error(\"expected \" + expected + \" got \" + actual);\n" +
                "}\n" +
                "int main() {\n" +
                "  std::istringstream is(\"cyaebda\");\n" +
                "  Lexer lexer(is);\n" +
                "  Parser parser(lexer);\n" +
                "  Ast::E* e = parser.E();\n" +
                "  eq(\"E{A{'c', 'y', D#1{C{'a', 'e'}, 'b'}, ['d']}, 'a'}\", e->toString());\n" +
                "  if (e->parent != nullptr) throw std::runtime_error(\"root parent\");\n" +
                "  if (e->A_->parent != e) throw std::runtime_error(\"A parent\");\n" +
                "  if (e->A_->D_->parent != e->A_) throw std::runtime_error(\"D parent\");\n" +
                "  if (e->A_->D_->alt1->parent != e->A_->D_ || e->A_->D_->alt1->holder != e->A_->D_)\n" +
                "    throw std::runtime_error(\"D alt\");\n" +
                "  if (e->A_->D_->alt1->C_->parent != e->A_->D_->alt1) throw std::runtime_error(\"C parent\");\n" +
                "  return 0;\n" +
                "}\n");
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
    public void rdpJavaOrderedAndBacktracking() throws Exception {
        var dir = dir("rdp-java");
        var grammar = new File(dir, "ordered.g");
        Files.writeString(grammar.toPath(),
                "token{\n" +
                "  a: \"a\";\n" +
                "  b: \"b\";\n" +
                "  c: \"c\";\n" +
                "  x: \"x\";\n" +
                "  y: \"y\";\n" +
                "}\n" +
                "E: a b | a;\n" +
                "G: a* a b | a x;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);

        var parser = read(dir, "Parser.java");
        Assert.assertTrue(parser.contains("ParseFailure"));
        Assert.assertTrue(parser.contains("int altMark"));
        Assert.assertTrue(parser.contains("ts.reset("));
        Assert.assertTrue(parser.contains("expect(Tokens.a, \"a\")"));
        Assert.assertTrue("expected FIRST-set fast path", parser.contains("&& (ts.la.type == Tokens.a)"));

        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String rule, String in) throws Exception {\n" +
                "    Lexer l = new Lexer(new java.io.StringReader(in));\n" +
                "    Parser p = new Parser(l);\n" +
                "    return Parser.class.getDeclaredMethod(rule).invoke(p).toString();\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    if (!parse(\"E\", \"ab\").equals(\"E#1{'a', 'b'}\")) throw new AssertionError(parse(\"E\", \"ab\"));\n" +
                "    if (!parse(\"E\", \"a\").equals(\"E#2{'a'}\")) throw new AssertionError(parse(\"E\", \"a\"));\n" +
                "    if (!parse(\"G\", \"aab\").equals(\"G#1{['a'], 'a', 'b'}\")) throw new AssertionError(parse(\"G\", \"aab\"));\n" +
                "    if (!parse(\"G\", \"ax\").equals(\"G#2{'a', 'x'}\")) throw new AssertionError(parse(\"G\", \"ax\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
    }

    @Test
    public void rdpJavaFullGrammarSample() throws Exception {
        var dir = dir("rdp-java-grammar");
        var tree = tree("src/test/resources/java/JavaParser.g");
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        Files.writeString(new File(dir, "RdpJavaSample.java").toPath(),
                "import java.nio.file.*;\n" +
                "public class RdpJavaSample {\n" +
                "  static String parse(String file) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.File(file)));\n" +
                "    Ast.compilationUnit unit = p.compilationUnit();\n" +
                "    if (p.ts.la.type != Tokens.EOF) throw new AssertionError(file + \": trailing tokens at \" + p.ts.position());\n" +
                "    return unit.toString();\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    String s = parse(args[0]);\n" +
                "    if (!s.startsWith(\"compilationUnit#1{\")) throw new AssertionError(s.substring(0, Math.min(120, s.length())));\n" +
                "    for (String part : new String[]{\"classDeclaration\", \"methodDeclaration\", \"fieldDeclaration\",\n" +
                "        \"methodCall\", \"'outer'\", \"'a'\", \"inner_static\", \"PRIM_expression\", \"expression20\"}) {\n" +
                "      if (!s.contains(part)) throw new AssertionError(\"missing \" + part);\n" +
                "    }\n" +
                "    for (int i = 1; i < args.length; i++) parse(args[i]);\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpJavaSample",
                new File("src/test/resources/java/a.java.res").getAbsolutePath(),
                new File("src/main/java/mesut/parserx/gen/ast/AstGen.java").getAbsolutePath(),
                new File("src/main/java/mesut/parserx/gen/ItemBase.java").getAbsolutePath(),
                new File("src/main/java/mesut/parserx/dfa/parser/Lexer.java").getAbsolutePath(),
                new File("src/test/java/GreedyTest.java").getAbsolutePath());
    }

    @Test
    public void rdpJavaChoicePrediction() throws Exception {
        var dir = dir("rdp-java-predict");
        var grammar = new File(dir, "predict.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; lp: \"(\"; rp: \")\"; semi: \";\"; }\n" +
                "E: P semi;\n" +
                "P: a | a lp rp;\n" +
                "S: Q b;\n" +
                "Q: a | a b;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        var parser = read(dir, "Parser.java");
        Assert.assertTrue("expected speculative prediction", parser.contains("predBest"));
        Assert.assertTrue("expected rollback after prediction probe", parser.contains("ts.reset(altMark"));
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String rule, String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    return Parser.class.getDeclaredMethod(rule).invoke(p).toString();\n" +
                "  }\n" +
                "  static void eq(String expected, String actual) {\n" +
                "    if (!expected.equals(actual)) throw new AssertionError(\"expected \" + expected + \" got \" + actual);\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    eq(\"E{P#2{'a', '(', ')'}, ';'}\", parse(\"E\", \"a();\"));\n" +
                "    eq(\"E{P#1{'a'}, ';'}\", parse(\"E\", \"a;\"));\n" +
                "    eq(\"S{Q#1{'a'}, 'b'}\", parse(\"S\", \"ab\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
    }

    @Test
    public void rdpJavaCrossRuleGreedy() throws Exception {
        var dir = dir("rdp-java-cross");
        var tree = Tree.makeTree(new File("src/test/resources/greedy/b.g"));
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    return p.E().toString();\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    if (!parse(\"caba\").equals(\"E{A{'c', B{'a', 'b'}}, 'a'}\")) throw new AssertionError(parse(\"caba\"));\n" +
                "    if (!parse(\"caa\").equals(\"E{A{'c'}, 'a'}\")) throw new AssertionError(parse(\"caa\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");

        var loopDir = dir("rdp-java-loop2");
        var loopTree = Tree.makeTree(new File("src/test/resources/lldfa/greedy-loop2.g"));
        loopTree.options.outDir = loopDir.getAbsolutePath();
        RdpParserGen.gen(loopTree, Lang.JAVA);
        Files.writeString(new File(loopDir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    return p.E().toString();\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    if (!parse(\"aax\").equals(\"E#1{A#1{'a'}, B#1{'a'}, 'x'}\")) throw new AssertionError(parse(\"aax\"));\n" +
                "    if (!parse(\"aaax\").equals(\"E#1{['a'], A#1{'a'}, B#1{'a'}, 'x'}\")) throw new AssertionError(parse(\"aaax\"));\n" +
                "    if (!parse(\"ay\").equals(\"E#2{'a', 'y'}\")) throw new AssertionError(parse(\"ay\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(loopDir);
        runJava(loopDir, "RdpCheck");
    }

    @Test
    public void rdpJavaPackratMemoization() throws Exception {
        var dir = dir("rdp-java-memo");
        var grammar = new File(dir, "memo.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; c: \"c\"; }\n" +
                "E: A b | A c;\n" +
                "Z: A A;\n" +
                "A: a;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        var parser = read(dir, "Parser.java");
        Assert.assertTrue("expected memo table", parser.contains("class Memo"));
        Assert.assertTrue("expected memo lookup", parser.contains("memo.get(memoKey)"));
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String rule, String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    return Parser.class.getDeclaredMethod(rule).invoke(p).toString();\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    if (!parse(\"E\", \"ac\").equals(\"E#2{A{'a'}, 'c'}\")) throw new AssertionError(parse(\"E\", \"ac\"));\n" +
                "    if (!parse(\"E\", \"ab\").equals(\"E#1{A{'a'}, 'b'}\")) throw new AssertionError(parse(\"E\", \"ab\"));\n" +
                "    if (!parse(\"Z\", \"aa\").equals(\"Z{A{'a'}, A{'a'}}\")) throw new AssertionError(parse(\"Z\", \"aa\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
    }

    @Test
    public void rdpJavaNullableAltFallback() throws Exception {
        var dir = dir("rdp-java-nullable");
        var grammar = new File(dir, "nullable.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; }\n" +
                "E: a? | b;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    return p.E().toString();\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    if (!parse(\"b\").equals(\"E#2{'b'}\")) throw new AssertionError(parse(\"b\"));\n" +
                "    if (!parse(\"a\").equals(\"E#1{'a'}\")) throw new AssertionError(parse(\"a\"));\n" +
                "    if (!parse(\"\").equals(\"E#1{}\")) throw new AssertionError(parse(\"\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
    }

    @Test
    public void rdpJavaLeftRecursion() throws Exception {
        var dir = dir("rdp-java-left");
        var tree = Tree.makeTree(new File("src/test/resources/lldfa/left.g"));
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String rule, String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    return Parser.class.getDeclaredMethod(rule).invoke(p).toString();\n" +
                "  }\n" +
                "  static void eq(String expected, String actual) {\n" +
                "    if (!expected.equals(actual)) throw new AssertionError(\"expected \" + expected + \" got \" + actual);\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    eq(\"A#3{'c'}\", parse(\"A\", \"c\"));\n" +
                "    eq(\"A#1{A#3{'c'}, 'a'}\", parse(\"A\", \"ca\"));\n" +
                "    eq(\"A#2{A#1{A#3{'c'}, 'a'}, 'b'}\", parse(\"A\", \"cab\"));\n" +
                "    eq(\"B#1{B#1{B#2{['b', 'b', 'b'], 'c'}, 'a'}, 'a'}\", parse(\"B\", \"bbbcaa\"));\n" +
                "    eq(\"C#1{C#3{'x'}, ['a', 'a', 'a'], 'b'}\", parse(\"C\", \"xaaab\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
    }

    @Test
    public void rdpJavaGreedyAndRollback() throws Exception {
        var dir = dir("rdp-java-greedy");
        var tree = Tree.makeTree(new File("src/test/resources/greedy/a.g"));
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String rule, String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    return Parser.class.getDeclaredMethod(rule).invoke(p).toString();\n" +
                "  }\n" +
                "  static void eq(String expected, String actual) {\n" +
                "    if (!expected.equals(actual)) throw new AssertionError(\"expected \" + expected + \" got \" + actual);\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    eq(\"E{A{'c', 'y'}, 'a'}\", parse(\"E\", \"cya\"));\n" +
                "    eq(\"E{A{'c', 'y', D#1{C{'a', 'e'}, 'b'}, ['d']}, 'a'}\", parse(\"E\", \"cyaebda\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");

        var optDir = dir("rdp-java-optback");
        var optGrammar = new File(optDir, "optback.g");
        Files.writeString(optGrammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; }\n" +
                "E: A? a b;\n" +
                "A: a;\n");
        var optTree = Tree.makeTree(optGrammar);
        optTree.options.outDir = optDir.getAbsolutePath();
        RdpParserGen.gen(optTree, Lang.JAVA);
        var parser = read(optDir, "Parser.java");
        Assert.assertTrue(parser.contains("reportFailure"));
        Files.writeString(new File(optDir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    return p.E().toString();\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    if (!parse(\"ab\").equals(\"E{'a', 'b'}\")) throw new AssertionError(parse(\"ab\"));\n" +
                "    if (!parse(\"aab\").equals(\"E{A{'a'}, 'a', 'b'}\")) throw new AssertionError(parse(\"aab\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(optDir);
        runJava(optDir, "RdpCheck");
    }

    @Test
    public void rdpJavaErrorsAndEmptyAlt() throws Exception {
        var dir = dir("rdp-java-errors");
        var grammar = new File(dir, "err.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; c: \"c\"; }\n" +
                "E: a b | a c;\n" +
                "F: a | %epsilon;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(\"a\")));\n" +
                "    try {\n" +
                "      p.E();\n" +
                "      throw new AssertionError(\"expected failure\");\n" +
                "    } catch (Parser.ParseFailure e) {\n" +
                "      if (!e.getMessage().contains(\"expecting: c\")) throw new AssertionError(e.getMessage());\n" +
                "    }\n" +
                "    Parser empty = new Parser(new Lexer(new java.io.StringReader(\"\")));\n" +
                "    if (!empty.F().toString().equals(\"F#2{}\")) throw new AssertionError(empty.F().toString());\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
    }

    @Test
    public void javaLexerBacktracksLookahead() throws Exception {
        var dir = dir("lexer-java-backtrack");
        var grammar = new File(dir, "ops.g");
        Files.writeString(grammar.toPath(),
                "token{\n" +
                "  gt: \">\";\n" +
                "  lt: \"<\";\n" +
                "  ge: \">=\";\n" +
                "  rsh: \">>=\";\n" +
                "  lsh: \"<<=\";\n" +
                "  ursh: \">>>=\";\n" +
                "  ws: [ \\t\\r\\n]+ -> skip;\n" +
                "}\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        LexerGenerator.gen(tree, Lang.JAVA);
        Files.writeString(new File(dir, "LexerCheck.java").toPath(),
                "public class LexerCheck {\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    String in = \">> << >= >>= <<= >>>= \";\n" +
                "    String[] names = {\"gt\", \"gt\", \"lt\", \"lt\", \"ge\", \"rsh\", \"lsh\", \"ursh\"};\n" +
                "    String[] values = {\">\", \">\", \"<\", \"<\", \">=\", \">>=\", \"<<=\", \">>>=\"};\n" +
                "    int[] offsets = {0, 1, 3, 4, 6, 9, 13, 17};\n" +
                "    Lexer lexer = new Lexer(new java.io.StringReader(in));\n" +
                "    for (int i = 0; i < names.length; i++) {\n" +
                "      Token t = lexer.next();\n" +
                "      if (!t.name.equals(names[i]) || !t.value.equals(values[i]) || t.offset != offsets[i] || t.line != 1)\n" +
                "        throw new AssertionError(i + \": \" + t.name + \" \" + t.value + \" offset=\" + t.offset + \" line=\" + t.line);\n" +
                "    }\n" +
                "    if (lexer.next().type != 0) throw new AssertionError(\"expected EOF\");\n" +
                "    Lexer lines = new Lexer(new java.io.StringReader(\">\\n>\"));\n" +
                "    if (lines.next().line != 1) throw new AssertionError(\"first line\");\n" +
                "    if (lines.next().line != 2) throw new AssertionError(\"second line\");\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "LexerCheck");
    }

    @Test
    public void cppLexerBacktracksLookahead() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var dir = dir("lexer-cpp-backtrack");
        var grammar = new File(dir, "ops.g");
        Files.writeString(grammar.toPath(),
                "token{\n" +
                "  gt: \">\";\n" +
                "  lt: \"<\";\n" +
                "  ge: \">=\";\n" +
                "  rsh: \">>=\";\n" +
                "  lsh: \"<<=\";\n" +
                "  ursh: \">>>=\";\n" +
                "  ws: [ \\t\\r\\n]+ -> skip;\n" +
                "}\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        LexerGenerator.gen(tree, Lang.CPP);
        runCpp(dir, "main",
                "#include \"Lexer.h\"\n" +
                "#include <sstream>\n" +
                "#include <stdexcept>\n" +
                "#include <string>\n" +
                "static void check(Token* t, const std::string& name, const std::string& value) {\n" +
                "  if (t->name != name || t->value != value)\n" +
                "    throw std::runtime_error(\"expected \" + name + \" \" + value + \" got \" + t->name + \" \" + t->value);\n" +
                "}\n" +
                "int main() {\n" +
                "  std::istringstream in(\">> << >= >>= <<= >>>= \");\n" +
                "  Lexer lexer(in);\n" +
                "  check(lexer.next(), \"gt\", \">\");\n" +
                "  check(lexer.next(), \"gt\", \">\");\n" +
                "  check(lexer.next(), \"lt\", \"<\");\n" +
                "  check(lexer.next(), \"lt\", \"<\");\n" +
                "  check(lexer.next(), \"ge\", \">=\");\n" +
                "  check(lexer.next(), \"rsh\", \">>=\");\n" +
                "  check(lexer.next(), \"lsh\", \"<<=\");\n" +
                "  check(lexer.next(), \"ursh\", \">>>=\");\n" +
                "  if (lexer.next()->type != 0) throw std::runtime_error(\"expected EOF\");\n" +
                "  return 0;\n" +
                "}\n");
    }

    @Test
    public void rdpJavaPredictionEdgeCases() throws Exception {
        var dir = dir("rdp-java-predict-edge");
        var grammar = new File(dir, "edge.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; c: \"c\"; d: \"d\"; }\n" +
                "E: A d;\n" +
                "A: B | B a;\n" +
                "B: a | a b;\n" +
                "N: P c;\n" +
                "P: a? | a b;\n" +
                "L: Q* c;\n" +
                "Q: a | a b;\n" +
                "H: (a | %epsilon) b;\n" +
                "O: R? b c;\n" +
                "R: a;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String rule, String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    Object r = Parser.class.getDeclaredMethod(rule, Parser.RdpFollow.class).invoke(p, Parser.rdpFollowEmpty);\n" +
                "    if (p.ts.la.type != Tokens.EOF) throw new AssertionError(\"trailing tokens for \" + rule + \" \" + in);\n" +
                "    return r.toString();\n" +
                "  }\n" +
                "  static void eq(String expected, String actual) {\n" +
                "    if (!expected.equals(actual)) throw new AssertionError(\"expected \" + expected + \" got \" + actual);\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    eq(\"E{A#1{B#1{'a'}}, 'd'}\", parse(\"E\", \"ad\"));\n" +
                "    eq(\"E{A#1{B#2{'a', 'b'}}, 'd'}\", parse(\"E\", \"abd\"));\n" +
                "    eq(\"E{A#2{B#2{'a', 'b'}, 'a'}, 'd'}\", parse(\"E\", \"abad\"));\n" +
                "    eq(\"N{P#1{}, 'c'}\", parse(\"N\", \"c\"));\n" +
                "    eq(\"N{P#1{'a'}, 'c'}\", parse(\"N\", \"ac\"));\n" +
                "    eq(\"N{P#2{'a', 'b'}, 'c'}\", parse(\"N\", \"abc\"));\n" +
                "    eq(\"L{'c'}\", parse(\"L\", \"c\"));\n" +
                "    eq(\"L{[Q#1{'a'}], 'c'}\", parse(\"L\", \"ac\"));\n" +
                "    eq(\"L{[Q#2{'a', 'b'}], 'c'}\", parse(\"L\", \"abc\"));\n" +
                "    eq(\"L{[Q#1{'a'}, Q#2{'a', 'b'}], 'c'}\", parse(\"L\", \"aabc\"));\n" +
                "    eq(\"L{[Q#2{'a', 'b'}, Q#1{'a'}], 'c'}\", parse(\"L\", \"abac\"));\n" +
                "    eq(\"H{Hg1#2{}, 'b'}\", parse(\"H\", \"b\"));\n" +
                "    eq(\"H{Hg1#1{'a'}, 'b'}\", parse(\"H\", \"ab\"));\n" +
                "    eq(\"O{'b', 'c'}\", parse(\"O\", \"bc\"));\n" +
                "    eq(\"O{R{'a'}, 'b', 'c'}\", parse(\"O\", \"abc\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
    }

    @Test
    public void rdpJavaFollowContextAtCallSites() throws Exception {
        var dir = dir("rdp-java-follow-ctx");
        var grammar = new File(dir, "ctx.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; c: \"c\"; }\n" +
                "T: E c;\n" +
                "E: P b;\n" +
                "F: P c;\n" +
                "P: a | a b;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String rule, String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    return Parser.class.getDeclaredMethod(rule).invoke(p).toString();\n" +
                "  }\n" +
                "  static void eq(String expected, String actual) {\n" +
                "    if (!expected.equals(actual)) throw new AssertionError(\"expected \" + expected + \" got \" + actual);\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    eq(\"T{E{P#1{'a'}, 'b'}, 'c'}\", parse(\"T\", \"abc\"));\n" +
                "    eq(\"E{P#1{'a'}, 'b'}\", parse(\"E\", \"ab\"));\n" +
                "    eq(\"F{P#2{'a', 'b'}, 'c'}\", parse(\"F\", \"abc\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
    }

    @Test
    public void rdpJavaLeftRecursionPredictionAndMemo() throws Exception {
        var dir = dir("rdp-java-left-pred-memo");
        var grammar = new File(dir, "mix.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; c: \"c\"; }\n" +
                "A: A a | A b | c;\n" +
                "P: a | a b;\n" +
                "Z: P A;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        var parser = read(dir, "Parser.java");
        Assert.assertTrue("expected prediction in helper rule", parser.contains("predBest"));
        Assert.assertTrue("expected packrat memo table", parser.contains("class Memo"));
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  static String parse(String rule, String in) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(in)));\n" +
                "    return Parser.class.getDeclaredMethod(rule).invoke(p).toString();\n" +
                "  }\n" +
                "  static void eq(String expected, String actual) {\n" +
                "    if (!expected.equals(actual)) throw new AssertionError(\"expected \" + expected + \" got \" + actual);\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    eq(\"Z{P#2{'a', 'b'}, A#1{A#3{'c'}, 'a'}}\", parse(\"Z\", \"abca\"));\n" +
                "    eq(\"Z{P#2{'a', 'b'}, A#2{A#1{A#3{'c'}, 'a'}, 'b'}}\", parse(\"Z\", \"abcab\"));\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
    }

    @Test
    public void rdpJavaMemoizedFailureDiagnostics() throws Exception {
        var dir = dir("rdp-java-memo-fail");
        var grammar = new File(dir, "memofail.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; c: \"c\"; d: \"d\"; x: \"x\"; }\n" +
                "E: A b | A c;\n" +
                "A: a d;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        File check = new File(dir, "RdpCheck.java");
        Files.writeString(check.toPath(),
                "public class RdpCheck {\n" +
                "  static String fail(String in) throws Exception {\n" +
                "    try {\n" +
                "      new Parser(new Lexer(new java.io.StringReader(in))).E();\n" +
                "      throw new AssertionError(\"expected failure for \" + in);\n" +
                "    } catch (Parser.ParseFailure e) {\n" +
                "      return e.getMessage();\n" +
                "    }\n" +
                "  }\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    String m = fail(\"ax\");\n" +
                "    if (!m.contains(\"expecting: d\") || !m.contains(\"at 1\")) throw new AssertionError(m);\n" +
                "    m = fail(\"ab\");\n" +
                "    if (!m.contains(\"expecting: d\") || !m.contains(\"at 1\")) throw new AssertionError(m);\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
        //a cached failure must update farthest diagnostics when replayed
        Assert.assertTrue(read(dir, "Parser.java").contains("memoEntry.failMsg"));
    }

    @Test
    public void rdpJavaActionsExcludedFromPredictionAndMemo() throws Exception {
        var dir = dir("rdp-java-action-exclude");
        Files.writeString(new File(dir, "ActionSink.java").toPath(),
                "public class ActionSink { public static int count = 0; }\n");
        var grammar = new File(dir, "action.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; c: \"c\"; }\n" +
                "E: N b | N c;\n" +
                "N: a @{ActionSink.count++;}@;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.JAVA);
        var parser = read(dir, "Parser.java");
        Assert.assertFalse("actions must disable speculative prediction", parser.contains("predBest"));
        Assert.assertFalse("actions must disable memo table", parser.contains("class Memo"));
        Assert.assertFalse("actions must disable memo lookup", parser.contains("memo.get"));
        Files.writeString(new File(dir, "RdpCheck.java").toPath(),
                "public class RdpCheck {\n" +
                "  public static void main(String[] args) throws Exception {\n" +
                "    Parser p = new Parser(new Lexer(new java.io.StringReader(\"ab\")));\n" +
                "    String s = p.E().toString();\n" +
                "    if (!s.equals(\"E#1{N{'a'}, 'b'}\")) throw new AssertionError(s);\n" +
                "    if (ActionSink.count != 1) throw new AssertionError(\"action count=\" + ActionSink.count);\n" +
                "  }\n" +
                "}\n");
        compileJava(dir);
        runJava(dir, "RdpCheck");
    }

    @Test
    public void rdpCppCompile() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var dir = dir("rdp-cpp");
        var tree = tree("examples/calc.g");
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.CPP);
        var parser = read(dir, "Parser.cpp");
        Assert.assertTrue(parser.contains("ParseFailure"));
        Assert.assertTrue(parser.contains("ts.mark()"));
        Assert.assertTrue(parser.contains("ts.reset("));
        Assert.assertTrue(parser.contains("expect(Tokens::"));
        Assert.assertTrue("expected memo table", parser.contains("memo.find(memoKey)"));
        compileCpp(dir);

        var nsDir = dir("rdp-cpp-ns");
        var nsTree = tree("src/test/resources/greedy/b.g");
        nsTree.options.outDir = nsDir.getAbsolutePath();
        nsTree.options.namespace = "myns";
        RdpParserGen.gen(nsTree, Lang.CPP);
        Assert.assertTrue(read(nsDir, "Parser.h").contains("namespace myns {"));
        compileCpp(nsDir);

        var leftDir = dir("rdp-cpp-left");
        var leftTree = tree("src/test/resources/lldfa/left.g");
        leftTree.options.outDir = leftDir.getAbsolutePath();
        RdpParserGen.gen(leftTree, Lang.CPP);
        compileCpp(leftDir);

        var predDir = dir("rdp-cpp-predict");
        var predGrammar = new File(predDir, "predict.g");
        Files.writeString(predGrammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; lp: \"(\"; rp: \")\"; semi: \";\"; }\n" +
                "E: P semi;\n" +
                "P: a | a lp rp;\n" +
                "S: Q b;\n" +
                "Q: a | a b;\n");
        var generatePred = Tree.makeTree(predGrammar);
        generatePred.options.outDir = predDir.getAbsolutePath();
        RdpParserGen.gen(generatePred, Lang.CPP);
        Assert.assertTrue(read(predDir, "Parser.cpp").contains("predBest"));
        compileCpp(predDir);
    }

    @Test
    public void rdpCppRuntimeEdgeCases() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var dir = dir("rdp-cpp-runtime-edge");
        var grammar = new File(dir, "edge.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; c: \"c\"; d: \"d\"; x: \"x\"; }\n" +
                "T: E c;\n" +
                "E: P b;\n" +
                "F: P c;\n" +
                "P: a | a b;\n" +
                "Q: a? | a b;\n" +
                "N: Q c;\n" +
                "A: A a | A b | c;\n" +
                "Z: P A;\n" +
                "D: W b | W c;\n" +
                "W: a d;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.CPP);
        Assert.assertTrue("expected call-site follow", read(dir, "Parser.cpp").contains("followCtx"));
        runCpp(dir, "main",
                "#include \"Parser.h\"\n" +
                "#include \"Lexer.h\"\n" +
                "#include <sstream>\n" +
                "#include <stdexcept>\n" +
                "#include <string>\n" +
                "template <class F> static std::string parse(F fn, const std::string& in) {\n" +
                "  std::istringstream is(in);\n" +
                "  Lexer lexer(is);\n" +
                "  Parser parser(lexer);\n" +
                "  return fn(parser)->toString();\n" +
                "}\n" +
                "static void eq(const std::string& expected, const std::string& actual) {\n" +
                "  if (expected != actual) throw std::runtime_error(\"expected \" + expected + \" got \" + actual);\n" +
                "}\n" +
                "static void expectFailD(const std::string& in) {\n" +
                "  std::istringstream is(in);\n" +
                "  Lexer lexer(is);\n" +
                "  Parser parser(lexer);\n" +
                "  try {\n" +
                "    parser.D();\n" +
                "  } catch (ParseFailure& ex) {\n" +
                "    std::string msg = ex.what();\n" +
                "    if (msg.find(\"expecting: d\") == std::string::npos || msg.find(\"at 1\") == std::string::npos)\n" +
                "      throw std::runtime_error(\"bad diagnostic: \" + msg);\n" +
                "    return;\n" +
                "  }\n" +
                "  throw std::runtime_error(\"expected failure\");\n" +
                "}\n" +
                "int main() {\n" +
                "  eq(\"T{E{P#1{'a'}, 'b'}, 'c'}\", parse([](Parser& p) { return p.T(); }, \"abc\"));\n" +
                "  eq(\"F{P#2{'a', 'b'}, 'c'}\", parse([](Parser& p) { return p.F(); }, \"abc\"));\n" +
                "  eq(\"N{Q#1{}, 'c'}\", parse([](Parser& p) { return p.N(); }, \"c\"));\n" +
                "  eq(\"N{Q#2{'a', 'b'}, 'c'}\", parse([](Parser& p) { return p.N(); }, \"abc\"));\n" +
                "  eq(\"Z{P#2{'a', 'b'}, A#1{A#3{'c'}, 'a'}}\", parse([](Parser& p) { return p.Z(); }, \"abca\"));\n" +
                "  expectFailD(\"ax\");\n" +
                "  return 0;\n" +
                "}\n");
    }

    @Test
    public void rdpCppRuntimePredictionAndErrors() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var dir = dir("rdp-cpp-runtime-predict");
        var grammar = new File(dir, "predict.g");
        Files.writeString(grammar.toPath(),
                "token{ a: \"a\"; b: \"b\"; lp: \"(\"; rp: \")\"; semi: \";\"; }\n" +
                "E: P semi;\n" +
                "P: a | a lp rp;\n" +
                "S: Q b;\n" +
                "Q: a | a b;\n");
        var tree = Tree.makeTree(grammar);
        tree.options.outDir = dir.getAbsolutePath();
        RdpParserGen.gen(tree, Lang.CPP);
        Assert.assertTrue(read(dir, "Parser.cpp").contains("predBest"));
        runCpp(dir, "main",
                "#include \"Parser.h\"\n" +
                "#include \"Lexer.h\"\n" +
                "#include <sstream>\n" +
                "#include <stdexcept>\n" +
                "#include <string>\n" +
                "static void eq(const std::string& expected, const std::string& actual) {\n" +
                "  if (expected != actual) throw std::runtime_error(\"expected \" + expected + \" got \" + actual);\n" +
                "}\n" +
                "static std::string parseE(const std::string& in) {\n" +
                "  std::istringstream is(in);\n" +
                "  Lexer lexer(is);\n" +
                "  Parser parser(lexer);\n" +
                "  Ast::E* e = parser.E();\n" +
                "  if (e->parent != nullptr) throw std::runtime_error(\"root parent not null\");\n" +
                "  if (e->P_ == nullptr || e->P_->parent != e) throw std::runtime_error(\"P parent mismatch\");\n" +
                "  if (e->P_->which == 2) {\n" +
                "    if (e->P_->alt2 == nullptr || e->P_->alt2->parent != e->P_) throw std::runtime_error(\"Alt2 parent mismatch\");\n" +
                "    if (e->P_->alt2->holder != e->P_) throw std::runtime_error(\"Alt2 holder mismatch\");\n" +
                "  }\n" +
                "  return e->toString();\n" +
                "}\n" +
                "static std::string parseS(const std::string& in) {\n" +
                "  std::istringstream is(in);\n" +
                "  Lexer lexer(is);\n" +
                "  Parser parser(lexer);\n" +
                "  Ast::S* s = parser.S();\n" +
                "  if (s->Q_ == nullptr || s->Q_->parent != s) throw std::runtime_error(\"Q parent mismatch\");\n" +
                "  return s->toString();\n" +
                "}\n" +
                "static void expectFailE(const std::string& in) {\n" +
                "  std::istringstream is(in);\n" +
                "  Lexer lexer(is);\n" +
                "  Parser parser(lexer);\n" +
                "  try {\n" +
                "    parser.E();\n" +
                "  } catch (ParseFailure& ex) {\n" +
                "    if (std::string(ex.what()).find(\"expecting: \") == std::string::npos)\n" +
                "      throw std::runtime_error(std::string(\"bad diagnostic: \") + ex.what());\n" +
                "    return;\n" +
                "  }\n" +
                "  throw std::runtime_error(\"expected parse failure\");\n" +
                "}\n" +
                "int main() {\n" +
                "  eq(\"E{P#2{'a', '(', ')'}, ';'}\", parseE(\"a();\"));\n" +
                "  eq(\"E{P#1{'a'}, ';'}\", parseE(\"a;\"));\n" +
                "  eq(\"S{Q#1{'a'}, 'b'}\", parseS(\"ab\"));\n" +
                "  expectFailE(\"a\");\n" +
                "  return 0;\n" +
                "}\n");
    }

    @Test
    public void rdpCppRuntimeGreedyAndLeftRecursion() throws Exception {
        Assume.assumeTrue("g++ not available", hasGpp());
        var greedyDir = dir("rdp-cpp-runtime-greedy");
        var greedyTree = tree("src/test/resources/greedy/a.g");
        greedyTree.options.outDir = greedyDir.getAbsolutePath();
        RdpParserGen.gen(greedyTree, Lang.CPP);
        runCpp(greedyDir, "main",
                "#include \"Parser.h\"\n" +
                "#include \"Lexer.h\"\n" +
                "#include <sstream>\n" +
                "#include <stdexcept>\n" +
                "#include <string>\n" +
                "static void eq(const std::string& expected, const std::string& actual) {\n" +
                "  if (expected != actual) throw std::runtime_error(\"expected \" + expected + \" got \" + actual);\n" +
                "}\n" +
                "static std::string parseE(const std::string& in) {\n" +
                "  std::istringstream is(in);\n" +
                "  Lexer lexer(is);\n" +
                "  Parser parser(lexer);\n" +
                "  return parser.E()->toString();\n" +
                "}\n" +
                "int main() {\n" +
                "  eq(\"E{A{'c', 'y'}, 'a'}\", parseE(\"cya\"));\n" +
                "  eq(\"E{A{'c', 'y', D#1{C{'a', 'e'}, 'b'}, ['d']}, 'a'}\", parseE(\"cyaebda\"));\n" +
                "  return 0;\n" +
                "}\n");

        var leftDir = dir("rdp-cpp-runtime-left");
        var leftTree = tree("src/test/resources/lldfa/left.g");
        leftTree.options.outDir = leftDir.getAbsolutePath();
        RdpParserGen.gen(leftTree, Lang.CPP);
        runCpp(leftDir, "main",
                "#include \"Parser.h\"\n" +
                "#include \"Lexer.h\"\n" +
                "#include <sstream>\n" +
                "#include <stdexcept>\n" +
                "#include <string>\n" +
                "static void eq(const std::string& expected, const std::string& actual) {\n" +
                "  if (expected != actual) throw std::runtime_error(\"expected \" + expected + \" got \" + actual);\n" +
                "}\n" +
                "static std::string parseA(const std::string& in) {\n" +
                "  std::istringstream is(in);\n" +
                "  Lexer lexer(is);\n" +
                "  Parser parser(lexer);\n" +
                "  return parser.A()->toString();\n" +
                "}\n" +
                "static std::string parseB(const std::string& in) {\n" +
                "  std::istringstream is(in);\n" +
                "  Lexer lexer(is);\n" +
                "  Parser parser(lexer);\n" +
                "  return parser.B()->toString();\n" +
                "}\n" +
                "static std::string parseC(const std::string& in) {\n" +
                "  std::istringstream is(in);\n" +
                "  Lexer lexer(is);\n" +
                "  Parser parser(lexer);\n" +
                "  return parser.C()->toString();\n" +
                "}\n" +
                "int main() {\n" +
                "  eq(\"A#3{'c'}\", parseA(\"c\"));\n" +
                "  eq(\"A#1{A#3{'c'}, 'a'}\", parseA(\"ca\"));\n" +
                "  eq(\"A#2{A#1{A#3{'c'}, 'a'}, 'b'}\", parseA(\"cab\"));\n" +
                "  eq(\"B#1{B#1{B#2{['b', 'b', 'b'], 'c'}, 'a'}, 'a'}\", parseB(\"bbbcaa\"));\n" +
                "  eq(\"C#1{C#3{'x'}, ['a', 'a', 'a'], 'b'}\", parseC(\"xaaab\"));\n" +
                "  return 0;\n" +
                "}\n");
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

    static void runJava(File dir, String mainClass, String... args) throws Exception {
        var out = new File(dir, "out");
        try (var cl = new URLClassLoader(new URL[]{out.toURI().toURL()})) {
            var cls = cl.loadClass(mainClass);
            var method = cls.getDeclaredMethod("main", String[].class);
            try {
                method.invoke(null, (Object) args);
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

    static void runCpp(File dir, String mainName, String mainSource) throws Exception {
        Files.writeString(new File(dir, mainName + ".cpp").toPath(), mainSource);
        var files = dir.listFiles((d, name) -> name.endsWith(".cpp"));
        Assert.assertNotNull(files);
        Arrays.sort(files, Comparator.comparing(File::getName));
        var cmd = new ArrayList<String>();
        cmd.add("g++");
        cmd.add("-std=c++17");
        cmd.add("-O0");
        cmd.add("-o");
        cmd.add("rdp_check");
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
        var run = new ProcessBuilder("./rdp_check");
        run.directory(dir);
        run.redirectErrorStream(true);
        process = run.start();
        output = new String(process.getInputStream().readAllBytes());
        code = process.waitFor();
        if (code != 0) {
            throw new AssertionError("generated cpp failed at runtime (" + dir + "):\n" + output);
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
