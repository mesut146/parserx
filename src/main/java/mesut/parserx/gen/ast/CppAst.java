package mesut.parserx.gen.ast;

import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.Options;
import mesut.parserx.gen.AstType;
import mesut.parserx.nodes.*;
import mesut.parserx.utils.CountingMap2;
import mesut.parserx.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.util.Optional;

public class CppAst {
    public Tree tree;
    CodeWriter astWriter = new CodeWriter(true);
    CodeWriter classes;
    Options options;
    //class name -> map of node -> count
    CountingMap2<String, String> varCount = new CountingMap2<>();
    String curRule;
    CodeWriter sourceWriter = new CodeWriter(true);

    public CppAst(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
    }

    void source() throws IOException {
        sourceWriter.append("#include \"%s.h\"", options.astClass);
        sourceWriter.append("");
        if (options.namespace != null) {
            sourceWriter.append("namespace %s {", options.namespace);
        }
        for (RuleDecl decl : tree.rules) {
            curRule = decl.baseName();
            sourceWriter.append("%s::%s::%s() = default;", options.astClass, decl.baseName(), decl.baseName());
            writePrinter(decl.baseName(), decl.rhs, sourceWriter, false);

            if (decl.rhs.isOr()) {
                int id = 1;
                for (Node ch : decl.rhs.asOr()) {
                    String alt = Utils.camel(decl.baseName()) + id;
                    sourceWriter.append("%s::%s::%s::%s() = default;", options.astClass, decl.baseName(), alt, alt);
                    writePrinter(alt, ch, sourceWriter, true);

                    id++;
                }
            }
        }
        if (options.namespace != null) {
            sourceWriter.append("}");
        }
        File file = new File(options.outDir, options.astClass + ".cpp");
        Utils.write(sourceWriter.get(), file);
    }

    public void genAst() throws IOException {
        //ns
        astWriter.append("#pragma once");
        astWriter.append("");
        astWriter.append("#include <vector>");
        astWriter.append("#include <string>");
        astWriter.append("#include <sstream>");
        astWriter.append("#include \"%s.h\"", options.tokenClass);
        astWriter.append("");
        if (options.namespace != null) {
            astWriter.append("namespace %s {", options.namespace);
        }

        astWriter.append("class %s{", options.astClass);
        astWriter.append("public:");
        //forwards
        for (RuleDecl decl : tree.rules) {
            astWriter.append("class %s;", decl.baseName());
        }
        astWriter.append("");

        for (RuleDecl decl : tree.rules) {
            curRule = decl.baseName();
            model(decl);
        }
        astWriter.down();
        astWriter.append("};");
        if (options.namespace != null) {
            astWriter.append("}");
        }

        File file = new File(options.outDir, options.astClass + ".h");
        Utils.write(astWriter.get(), file);
        varCount.clear();

        source();
    }

    void model(RuleDecl decl) {
        classes = new CodeWriter(true);
        astWriter.append("class %s{", decl.baseName());
        astWriter.append("public:");
        astWriter.append("%s();", decl.baseName());//ctor
        if (decl.rhs.isOr()) {
            //forward alts
            int id = 1;
            for (Node ch : decl.rhs.asOr()) {
                astWriter.append("class %s;", Utils.camel(decl.baseName()) + id);
                id++;
            }
            astWriter.append("");
        }
        AstType type = new AstType(options.astClass, decl.baseName());
        model(decl.rhs, type, "res", astWriter);
        astWriter.all(classes.get());
        //todo create parent
        astWriter.append("std::string toString();");
        astWriter.down();
        astWriter.append("};");
    }

    void writePrinter(String rule, Node rhs, CodeWriter c, boolean isAlt) {
        if (isAlt) {
            c.append("std::string %s::%s::%s::toString(){", options.astClass, curRule, rule);
            c.append("std::stringstream sb;");
            getPrint(rhs, c);
            c.append("return sb.str();");
        } else {
            c.append("std::string %s::%s::toString(){", options.astClass, rule);
            c.append("std::stringstream sb;");
            if (rhs.isOr()) {
                c.append("sb << \"%s#\" << which << \"{\";", rule);
            } else {
                c.append("sb << \"%s{\";", rule);
            }
            getPrint(rhs, c);
            c.append("sb << \"}\";");
            c.append("return sb.str();");
        }
        c.append("}");//toString
    }

    void getPrint(Node node, CodeWriter c) {
        if (node instanceof Factored) {
            var factored = (Factored) node;
            if (factored.original.isToken) {
                c.append("sb << \"'\" << %s->value << \"'\";", factored.astInfo.varName);
            } else {
                c.append("sb << %s->toString();", factored.astInfo.varName);
            }
        } else if (node.isName()) {
            Name name = node.asName();
            if (name.isToken) {
                c.append("sb << \"'\" << %s->value << \"'\";", node.astInfo.varName);
            } else {
                c.append("sb << %s->toString();", node.astInfo.varName);
            }
        } else if (node.isSequence()) {
            Sequence s = node.asSequence();
            c.append("bool first = true;");
            for (int i = 0; i < s.size(); i++) {
                Node ch = s.get(i);
                if (ch.isOptional()) {
                    var v = ch.asRegex().node.astInfo.varName;
                    c.append("if(%s != nullptr){", v);
                    c.append("if(!first) sb << \"%s\";", options.sequenceDelimiter);
                    getPrint(ch, c);
                    c.append("first = false;");
                    c.append("}");
                } else if (ch.isStar() || ch.isPlus()) {
                    var v = ch.asRegex().node.astInfo.varName;
                    c.append("if(!%s.empty()){", v);
                    c.append("if(!first) sb << \"%s\";", options.sequenceDelimiter);
                    getPrint(ch, c);
                    c.append("first = false;");
                    c.append("}");
                } else {
                    c.append("if(!first) sb << \"%s\";", options.sequenceDelimiter);
                    getPrint(ch, c);
                    c.append("first = false;");
                }
            }
        } else if (node.isRegex()) {
            Regex regex = node.asRegex();
            String v = regex.node.astInfo.varName;
            if (regex.isStar() || regex.isPlus()) {
                c.append("if(!%s.empty()){", v);
                c.append("sb << \"[\";");
                c.append("for(int i = 0;i < %s.size();i++){", v);
                if (regex.node.asName().isToken) {
                    c.append("sb << \"'\" << %s.at(i)->value << \"'\";", v);
                } else {
                    c.append("sb << %s.at(i)->toString();", v);
                }
                c.append("if(i < %s.size() - 1) sb << \"%s\";", v, options.arrayDelimiter);
                c.append("}");
                c.append("sb << ']';");
                c.append("}");
            } else {
                if (regex.node.asName().isToken) {
                    c.append("if(%s != nullptr) sb << %s->value;", v, v);
                } else {
                    c.append("if(%s != nullptr) sb << %s->toString();", v, v);
                }
            }
        } else if (node.isGroup()) {
            getPrint(node.asGroup().node, c);
        } else if (node.isOr()) {
            Or or = node.asOr();
            boolean first = true;
            for (int i = 0; i < or.size(); i++) {
                Node ch = or.get(i);
                if (ch.isEpsilon()) continue;
                c.append("%sif(which == %d){", first ? "" : "else ", i + 1);
                first = false;
                if (ch.isName()) {
                    getPrint(ch, c);
                } else {
                    c.append("sb << %s->toString();", ch.astInfo.varName);
                }
                c.append("}");//if
            }
        } else {
            throw new RuntimeException("invalid child");
        }
    }

    private void model(Node node, AstType outerCls, String outerVar, CodeWriter parent) {
        if (node.isSequence()) {
            for (Node ch : node.asSequence()) {
                model(ch, outerCls, outerVar, parent);
            }
        } else if (node instanceof Factored) {
            var factored = (Factored) node;
            parent.append("%s* %s;", factored.original.isToken ? options.tokenClass : factored.original.name, factored.astInfo.varName);
        } else if (node.isName()) {
            node.astInfo.outerVar = outerVar;
            Name name = node.asName();
            //recompute: a c++ member must not hide its own type name
            String varName = vName(name, outerCls.toString());
            name.astInfo.varName = varName;
            parent.append("%s* %s;", name.isToken ? options.tokenClass : name.name, varName);
        } else if (node.isRegex()) {
            node.astInfo.outerVar = outerVar;
            Regex regex = node.asRegex();
            Node ch = regex.node;
            if (regex.isOptional()) {
                model(ch, outerCls, outerVar, parent);
                //keep regex info in sync for printers
                regex.astInfo.varName = ch.astInfo.varName;
            } else {
                Name name = ch.asName();
                String vname = vName(name, outerCls.toString());
                ch.astInfo.varName = vname;
                regex.astInfo.varName = vname;
                ch.astInfo.isInLoop = true;
                ch.astInfo.outerVar = outerVar;
                String type = name.isToken ? options.tokenClass : name.name;
                parent.append("std::vector<%s*> %s;", type, vname);
            }
        } else if (node.isOr()) {
            parent.append("int which;");
            int num = 1;
            for (Node ch : node.asOr()) {
                if (ch.isEpsilon()) {
                    num++;
                    continue;
                }
                AstType clsName = new AstType(outerCls, Utils.camel(outerCls.name) + num);
                String v = outerCls.name.toLowerCase() + num;

                //in case of factorization pre-write some code
                ch.astInfo.which = Optional.of(num);
                //sequence
                //complex choice point inits holder
                ch.astInfo.altType = clsName;
                ch.astInfo.varName = v;
                ch.astInfo.outerVar = outerVar;
                parent.append("%s* %s;", clsName.name, v);
                CodeWriter c = new CodeWriter(false);
                c.append("class %s{", clsName.name);
                c.append("public:");
                c.append("%s();", clsName.name);//ctor
                c.append("%s* holder;", outerCls.cpp());
                model(ch, clsName, v, c);
                c.append("std::string toString();");
                c.append("};");
                classes.all(c.get());

                num++;
            }
        } else if (!node.isEpsilon()) {
            throw new RuntimeException("invalid node: " + node.getClass());
        }
    }

    //make incremental variable name with class scoped
    public String vName(Name name, String cls) {
        int i = varCount.get(cls, name.name);
        var base = name.name;
        //a member named like its own type hides the type in c++
        var typeName = name.isToken ? options.tokenClass : name.name;
        if (base.equals(typeName)) {
            base += "_";
        }
        if (i == 1) {
            return base;
        }
        return base + i;
    }
}
