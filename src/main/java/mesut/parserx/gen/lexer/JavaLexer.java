package mesut.parserx.gen.lexer;

import mesut.parserx.dfa.NFA;
import mesut.parserx.gen.Options;
import mesut.parserx.gen.Template;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;


public class JavaLexer {
    Template template;
    LexerGenerator gen;
    Options options;
    NFA dfa;

    public JavaLexer(LexerGenerator gen) {
        this.gen = gen;
        options = gen.tree.options;
        dfa = gen.dfa;
    }

    public void gen() throws IOException {
        template = new Template("lexer.java.template");
        if (options.packageName == null) {
            template.set("package", "");
        } else {
            template.set("package", "package " + options.packageName + ";\n");
        }
        LexerEmitter.setBaseVars(template, options);
        LexerEmitter.setStateLists(template, gen);
        template.set("members", LexerEmitter.members(gen, "    "));

        nameAndId();
        writeTrans();
        cmap();
        writeModes();
        writeActions();

        File file = new File(options.outDir, options.lexerClass + ".java");
        Utils.write(template.toString(), file);

        writeTokenClass();
    }

    private void writeActions() {
        template.set("actionCases", LexerEmitter.actionCases(gen));
    }

    private void writeModes() {
        template.set("modes", LexerEmitter.modeDecls(dfa, true));
        template.set("mode_map", LexerEmitter.modeMap(gen));
        template.set("printModes", LexerEmitter.printModes(dfa));
    }

    //write char ranges
    private void cmap() {
        template.set("cMap", LexerEmitter.cMap(dfa, "\"", "\"+\n            \""));
        template.set("cMapRegex", LexerEmitter.cMapRegex(LexerEmitter.sortedRanges(dfa)));
    }

    void writeTrans() {
        template.set("trans", LexerEmitter.transLiteral(dfa, true, "        ", "        ", " +\n"));
    }

    private void nameAndId() {
        template.set("id_list", LexerEmitter.idList(gen));
        template.set("name_list", LexerEmitter.nameList(gen));
    }

    private void writeTokenClass() throws IOException {
        var template = new Template("token.java.template");
        if (options.packageName == null) {
            template.set("package", "");
        } else {
            template.set("package", "package " + options.packageName + ";\n");
        }
        template.set("token_class", options.tokenClass);
        var out = new File(options.outDir, options.tokenClass + ".java");
        Utils.write(template.toString(), out);
    }
}
