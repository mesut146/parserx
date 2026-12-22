package mesut.parserx.gen.lexer;

import mesut.parserx.dfa.NFA;
import mesut.parserx.gen.Options;
import mesut.parserx.gen.Template;
import mesut.parserx.nodes.NodeList;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;

import static mesut.parserx.gen.lexer.LexerGenerator.makeOctal;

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
        template.set("lexer_class", options.lexerClass);
        template.set("token_class", options.tokenClass);
        template.set("next_token", options.lexerFunction);
        template.set("skip_list", NodeList.join(gen.skipList(), ","));
        template.set("final_list", NodeList.join(gen.acc(), ","));
        template.set("more", NodeList.join(gen.more(), ","));

        if (gen.tree.lexerMembers != null) {
            var sb = new StringBuilder();
            for (var member : gen.tree.lexerMembers.members) {
                sb.append("    ").append(member).append("\n");
            }
            template.set("members", sb.toString());
        } else {
            template.set("members", "");
        }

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
        var chunks = LexerEmitter.transChunks(dfa);
        var sb = new StringBuilder();
        sb.append("\"");
        sb.append(makeOctal(dfa.getAlphabet().size()));
        sb.append("\" +\n");
        for (int i = 0; i < chunks.size(); i++) {
            sb.append("        \"");
            sb.append(chunks.get(i));
            sb.append("\"");
            if (i < chunks.size() - 1) {
                sb.append(" +\n");
            }
        }
        template.set("trans", sb.toString());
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
