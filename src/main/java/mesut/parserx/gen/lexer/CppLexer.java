package mesut.parserx.gen.lexer;

import mesut.parserx.dfa.NFA;
import mesut.parserx.gen.Options;
import mesut.parserx.gen.Template;
import mesut.parserx.nodes.NodeList;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.util.*;


public class CppLexer {

    Template source;
    Template header;
    LexerGenerator gen;
    Options options;
    NFA dfa;

    public void gen(LexerGenerator gen) throws IOException {
        this.gen = gen;
        options = gen.tree.options;
        dfa = gen.dfa;
        header = new Template("lexer.h.template");
        source = new Template("lexer.cpp.template");

        writeHeader();
        writeSource();

        tokenHeader();
        tokenSource();
    }

    void writeHeader() throws IOException {
        //todo ns
        header.set("namespace_begin", namespaceBegin());
        header.set("namespace_end", namespaceEnd());
        header.set("lexer_class", options.lexerClass);
        header.set("token_class", options.tokenClass);
        header.set("next_token", options.lexerFunction);
        header.set("skip_list", NodeList.join(gen.skipList(), ","));
        header.set("final_list", NodeList.join(gen.acc(), ","));
        header.set("more", NodeList.join(gen.more(), ","));

        writeModes();
        writeMembers();
        nameAndId();
        writeTrans();
        cmap();

        File file = new File(options.outDir, options.lexerClass + ".h");
        Utils.write(header.toString(), file);
    }

    void writeModes() {
        header.set("modes", LexerEmitter.modeDecls(dfa, false));
        header.set("mode_map", LexerEmitter.modeMap(gen));
    }

    void writeMembers() {
        if (gen.tree.lexerMembers == null) {
            header.set("members", "");
            return;
        }
        var sb = new StringBuilder();
        for (var member : gen.tree.lexerMembers.members) {
            sb.append(member).append("\n");
        }
        header.set("members", sb.toString());
    }

    void writeActions() {
        source.set("actionCases", LexerEmitter.actionCases(gen));
    }

    void writePrintModes() {
        source.set("printModes", LexerEmitter.printModes(dfa));
    }

    void writeSource() throws IOException {
        source.set("lexer_class", options.lexerClass);
        source.set("token_class", options.tokenClass);
        source.set("next_token", options.lexerFunction);
        source.set("namespace_begin", namespaceBegin());
        source.set("namespace_end", namespaceEnd());
        writeActions();
        writePrintModes();
        File file = new File(options.outDir, options.lexerClass + ".cpp");
        Utils.write(source.toString(), file);
    }

    void writeTrans() {
        var chunks = LexerEmitter.transChunks(dfa);
        var sb = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            sb.append("\"");
            sb.append(chunks.get(i));
            sb.append("\"");
            if (i < chunks.size() - 1) {
                sb.append("\n        ");
            }
        }
        header.set("trans", sb.toString());
        source.set("trans_str_len", "" + LexerEmitter.transLength(dfa));
        header.set("max_trans", "" + dfa.lastState);
    }

    private void nameAndId() {
        header.set("id_list", LexerEmitter.idList(gen));
        header.set("name_list", LexerEmitter.nameList(gen));
    }

    //write char ranges
    private void cmap() {
        header.set("cMap", LexerEmitter.cMap(dfa, "L\"", "\"\n            L\""));
        header.set("cMapRegex", LexerEmitter.cMapRegex(LexerEmitter.sortedRanges(dfa)));
        header.set("max_input", "" + dfa.getAlphabet().size());
    }

    private void tokenSource() throws IOException {
        File out = new File(options.outDir, options.tokenClass + ".h");
        Template template = new Template("token.h.template");
        template.set("token_class", options.tokenClass);
        template.set("namespace_begin", namespaceBegin());
        template.set("namespace_end", namespaceEnd());
        Utils.write(template.toString(), out);
    }

    void tokenHeader() throws IOException {
        File out = new File(options.outDir, options.tokenClass + ".cpp");
        Template template = new Template("token.cpp.template");
        template.set("token_class", options.tokenClass);
        template.set("namespace_begin", namespaceBegin());
        template.set("namespace_end", namespaceEnd());
        Utils.write(template.toString(), out);
    }

    String namespaceBegin() {
        return options.namespace == null ? "" : "namespace " + options.namespace + " {";
    }

    String namespaceEnd() {
        return options.namespace == null ? "" : "}";
    }
}
