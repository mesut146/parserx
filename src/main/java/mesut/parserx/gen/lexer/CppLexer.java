package mesut.parserx.gen.lexer;

import mesut.parserx.dfa.NFA;
import mesut.parserx.gen.Options;
import mesut.parserx.gen.Template;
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
        LexerEmitter.setNamespace(header, options);
        LexerEmitter.setBaseVars(header, options);
        LexerEmitter.setStateLists(header, gen);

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
        header.set("members", LexerEmitter.members(gen, ""));
    }

    void writeActions() {
        source.set("actionCases", LexerEmitter.actionCases(gen));
    }

    void writePrintModes() {
        source.set("printModes", LexerEmitter.printModes(dfa));
    }

    void writeSource() throws IOException {
        LexerEmitter.setBaseVars(source, options);
        LexerEmitter.setNamespace(source, options);
        writeActions();
        writePrintModes();
        File file = new File(options.outDir, options.lexerClass + ".cpp");
        Utils.write(source.toString(), file);
    }

    void writeTrans() {
        header.set("trans", LexerEmitter.transLiteral(dfa, false, "", "        ", "\n"));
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

    void writeTokenFile(String resource, String fileName) throws IOException {
        Template template = new Template(resource);
        template.set("token_class", options.tokenClass);
        LexerEmitter.setNamespace(template, options);
        Utils.write(template.toString(), new File(options.outDir, fileName));
    }

    private void tokenSource() throws IOException {
        writeTokenFile("token.h.template", options.tokenClass + ".h");
    }

    void tokenHeader() throws IOException {
        writeTokenFile("token.cpp.template", options.tokenClass + ".cpp");
    }

}
