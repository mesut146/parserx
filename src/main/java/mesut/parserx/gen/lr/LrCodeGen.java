package mesut.parserx.gen.lr;

import mesut.parserx.gen.IdMap;
import mesut.parserx.gen.Lang;
import mesut.parserx.gen.Options;
import mesut.parserx.gen.Template;
import mesut.parserx.gen.lexer.LexerGenerator;
import mesut.parserx.nodes.Tree;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.util.List;

//table driven parser gen
public class LrCodeGen {
    public Options options;
    public LrDFAGen gen;
    Lang lang;
    IdMap idMap;
    Template template;
    LrGenModel model;

    public LrCodeGen(Tree tree, LrType type) {
        this(tree, type, Lang.JAVA);
    }

    public LrCodeGen(Tree tree, LrType type, Lang lang) {
        this.gen = new LrDFAGen(tree, type);
        this.options = tree.options;
        this.lang = lang;
    }

    public void gen() throws IOException {
        gen.generate();
        gen.checkAndReport();
        if (lang == Lang.CPP) {
            new LrCodeGenCpp(gen, options).gen();
            return;
        }
        idMap = LexerGenerator.gen(gen.tree, Lang.JAVA).idMap;

        template = new Template("lalr1.java.template");
        template.set("package", options.packageName == null ? "" : "package " + options.packageName + ";\n");
        template.set("parser_class", options.parserClass);
        template.set("lexer_class", options.lexerClass);
        template.set("lexer_method", options.lexerFunction);
        template.set("token_class", options.tokenClass);
        model = new LrGenModel(gen, idMap);
        template.set("ruleIds", join(model.ruleIds()));
        template.set("rhs_sizes", join(model.rhsSizes()));
        template.set("names", model.names());
        template.set("alt_map", join(model.altMap()));
        template.set("isPlus", LexerGenerator.writeIntArr(model.isPlusPacked()));
        template.set("isStar", LexerGenerator.writeIntArr(model.isStarPacked()));
        template.set("table_packed", model.tablePacked());
        var file = new File(options.outDir, options.parserClass + ".java");
        Utils.write(template.toString(), file);
        idMap.writeSym(options);

        var symbolTemplate = new Template("Node.java.template");
        symbolTemplate.set("package", options.packageName == null ? "" : "package " + options.packageName + ";\n");
        symbolTemplate.set("token_class", options.tokenClass);
        Utils.write(symbolTemplate.toString(), new File(options.outDir, "Node.java"));
    }

    static String join(List<Integer> list) {
        var sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(list.get(i));
        }
        return sb.toString();
    }
}
