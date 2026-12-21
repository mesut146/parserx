package lexer;

import common.Env;
import mesut.parserx.Main;
import mesut.parserx.gen.Lang;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.nodes.Tree;
import mesut.parserx.utils.Utils;

import java.io.*;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;

public class RealTest {

    public static void check(Tree tree, String... in) throws Exception {
        check(tree, false, in);
    }

    public static void check(Tree tree, boolean file, String... in) throws Exception {
        File tester = new File(Env.dotDir(), "LexerTester.java");
        Utils.write(Files.readString(Main.getResFile("LexerTester.java.template").toPath()), tester);

        String outDir = Env.dotDir().getAbsolutePath();
        tree.options.outDir = outDir;
        LexerGenerator.gen(tree, Lang.JAVA);

        File out = new File(outDir, "out");
        Env.deleteInside(out);
        out.mkdir();

        Env.compile(tree, tester, out.getName());

        //run in process instead of starting a jvm for every input
        try (var cl = new URLClassLoader(new URL[]{out.toURI().toURL()})) {
            var cls = cl.loadClass("LexerTester");
            var method = cls.getDeclaredMethod("tokens", String.class);
            for (String s : in) {
                String data = file ? Utils.read(new File(s)) : s;
                try {
                    System.out.println(method.invoke(null, data));
                } catch (InvocationTargetException e) {
                    throw new RuntimeException("err for input " + s, e.getCause());
                }
            }
        }
    }
}
