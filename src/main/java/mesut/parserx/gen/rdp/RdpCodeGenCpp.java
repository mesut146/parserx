package mesut.parserx.gen.rdp;

import mesut.parserx.gen.*;
import mesut.parserx.gen.IdMap;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.gen.lldfa.ParserGen;
import mesut.parserx.gen.lldfa.RecursionHandler;
import mesut.parserx.nodes.RuleDecl;
import mesut.parserx.nodes.Tree;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;

//ordered-choice backtracking recursive descent c++ parser generator
public class RdpCodeGenCpp {
    public static final String TOKEN_STREAM = "TokenStream";
    Tree tree;
    Options options;
    CodeWriter h = new CodeWriter(true);
    CodeWriter cpp = new CodeWriter(true);
    IdMap idMap;
    String parserClass;

    public RdpCodeGenCpp(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
        this.parserClass = options.parserClass;
    }

    public void gen() throws IOException {
        new RecursionHandler(tree).handleAll();
        idMap = LexerGenerator.gen(tree, Lang.CPP).idMap;
        writeTokens();
        writeTokenStream();
        header();
        writeSource();
        Utils.write(h.get(), new File(options.outDir, parserClass + ".h"));
        Utils.write(cpp.get(), new File(options.outDir, parserClass + ".cpp"));
    }

    void writeTokens() throws IOException {
        var w = new CodeWriter(true);
        w.append("#pragma once");
        w.append("");
        options.openNamespace(w);
        w.append("namespace Tokens {");
        for (int id = 0; id <= idMap.lastTokenId; id++) {
            var name = idMap.getName(id);
            var tokenName = id == 0 ? "EOF_" : name.name;
            w.append("constexpr int %s = %d;", tokenName, id);
        }
        w.append("}");
        options.closeNamespace(w);
        Utils.write(w.get(), new File(options.outDir, "Tokens.h"));
    }

    void writeTokenStream() throws IOException {
        var temp = new Template("token_stream.h.template");
        temp.set("lexer_class", options.lexerClass);
        temp.set("lexer_function", options.lexerFunction);
        temp.set("token_class", options.tokenClass);
        temp.set("token_stream_class", TOKEN_STREAM);
        temp.set("namespace_begin", options.namespaceBegin());
        temp.set("namespace_end", options.namespaceEnd());
        Utils.write(temp.toString(), new File(options.outDir, TOKEN_STREAM + ".h"));
    }

    void header() {
        h.append("#pragma once");
        h.append("");
        h.append("#include <vector>");
        h.append("#include <string>");
        h.append("#include <stdexcept>");
        h.append("#include \"%s.h\"", options.lexerClass);
        h.append("#include \"%s.h\"", TOKEN_STREAM);
        h.append("#include \"Tokens.h\"");
        h.append("#include \"%s.h\"", options.astClass);
        h.append("");
        options.openNamespace(h);
        h.append("struct ParseFailure : std::runtime_error {");
        h.append("ParseFailure(const std::string& message) : std::runtime_error(message) {}");
        h.append("};");
        h.append("");
        h.append("class %s {", parserClass);
        h.append("%s ts;", TOKEN_STREAM);
        h.append("int farthestPos = -1;");
        h.append("std::string farthestMsg;");
        h.append("");
        h.append("ParseFailure fail(const std::string& message);");
        h.append("ParseFailure reportFailure(const std::string& fallback);");
        h.append("");
        h.append("public:");
        h.append("%s(%s& lexer);", parserClass, options.lexerClass);
        h.append("%s* expect(int type, const std::string& name);", options.tokenClass);
        h.append("");
        for (var decl : tree.rules) {
            h.append("%s* %s;", decl.retType.cpp(), ruleHeader(decl));
        }
        h.down();
        h.append("};");
        options.closeNamespace(h);
    }

    String ruleHeader(RuleDecl decl) {
        return ParserGen.ruleHeader(decl, true);
    }

    void writeSource() {
        cpp.append("#include \"%s.h\"", parserClass);
        cpp.append("#include <stdexcept>");
        cpp.append("");
        options.openNamespace(cpp);
        cpp.append("%s::%s(%s& lexer) : ts(lexer) {", parserClass, parserClass, options.lexerClass);
        cpp.append("}");
        cpp.append("");
        cpp.append("ParseFailure %s::fail(const std::string& message) {", parserClass);
        cpp.append("int pos = ts.position();");
        cpp.append("if (pos >= farthestPos) {");
        cpp.append("farthestPos = pos;");
        cpp.append("farthestMsg = message;");
        cpp.append("}");
        cpp.append("return ParseFailure(message);");
        cpp.append("}");
        cpp.append("");
        cpp.append("ParseFailure %s::reportFailure(const std::string& fallback) {", parserClass);
        cpp.append("if (farthestPos >= 0) return ParseFailure(farthestMsg + \" at \" + std::to_string(farthestPos));");
        cpp.append("return ParseFailure(fallback);");
        cpp.append("}");
        cpp.append("");
        cpp.append("%s* %s::expect(int type, const std::string& name) {", options.tokenClass, parserClass);
        cpp.append("if (ts.la->type != type) throw fail(\"unexpected token: \" + ts.la->toString() + \" expecting: \" + name);");
        cpp.append("return ts.consume(type, name);");
        cpp.append("}");
        cpp.append("");
        for (var decl : tree.rules) {
            cpp.append("%s* %s::%s {", decl.retType.cpp(), parserClass, ruleHeader(decl));
            if (decl.recInfo != null && (decl.recInfo.isState || decl.recInfo.isRec)) {
                cpp.append("%s* res = nullptr;", decl.retType.cpp());
            } else {
                cpp.append("%s* res = new %s();", decl.retType.cpp(), decl.retType.cpp());
            }
            var writer = new RdpWriterCpp(cpp, tree);
            writer.writeRuleBody(decl);
            cpp.append("return res;");
            cpp.append("}");
            cpp.append("");
        }
        options.closeNamespace(cpp);
    }
}
