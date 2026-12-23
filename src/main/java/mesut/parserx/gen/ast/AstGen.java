package mesut.parserx.gen.ast;

import mesut.parserx.gen.ItemSetBase;
import mesut.parserx.gen.AstInfo;
import mesut.parserx.gen.AstType;
import mesut.parserx.gen.Lang;
import mesut.parserx.nodes.*;
import mesut.parserx.utils.CountingMap2;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

//generate ast file and astinfo per node
public class AstGen extends BaseVisitor<Void, Void> {
    Tree tree;
    Lang target;
    RuleDecl curRule;
    String outer;
    AstType outerCls;
    CountingMap2<String, String> varCount = new CountingMap2<>();
    //names that cannot be used as c++ members without hiding a type
    Set<String> reservedNames = new HashSet<>();
    Map<String, Set<String>> usedNames = new HashMap<>();

    public AstGen(Tree tree) {
        this(tree, Lang.JAVA);
    }

    public AstGen(Tree tree, Lang target) {
        this.tree = tree;
        this.target = target;
    }

    public static void gen(Tree tree, Lang target) throws IOException {
        new AstGen(tree, target).gen();
        if (target == Lang.JAVA) {
            new JavaAst(tree).genAst();
        } else if (target == Lang.CPP) {
            new CppAst(tree).genAst();
        }
    }

    //clear context dependent info so it is derived again for a new rule
    public static void resetAst(Node node) {
        node.astInfo = new AstInfo();
        if (node.isSequence()) {
            for (var ch : node.asSequence()) resetAst(ch);
        } else if (node.isOr()) {
            for (var ch : node.asOr()) resetAst(ch);
        } else if (node.isGroup()) {
            resetAst(node.asGroup().node);
        } else if (node.isRegex()) {
            resetAst(node.asRegex().node);
        }
    }

    public void gen() {
        initReservedNames();
        for (var decl : tree.rules) {
            //decl.retType = new AstType(tree.options.astClass, Utils.camel(decl.baseName()) + tree.options.nodeSuffix);
            decl.retType = new AstType(tree.options.astClass, decl.baseName() + tree.options.nodeSuffix);
            curRule = decl;
            outerCls = decl.retType;
            outer = "res";
            decl.rhs.accept(this, null);
        }
    }

    void initReservedNames() {
        if (target != Lang.CPP) return;
        for (var decl : tree.rules) {
            reservedNames.add(decl.baseName() + tree.options.nodeSuffix);
        }
        reservedNames.add(tree.options.tokenClass);
        reservedNames.add(tree.options.astClass);
        reservedNames.add("which");
        reservedNames.add("holder");
    }

    @Override
    public Void visitOr(Or or, Void arg) {
        for (int id = 1; id <= or.size(); id++) {
            var ch = or.get(id - 1);
            if (ch.isEpsilon()) continue;
            ch.astInfo.which = Optional.of(id);
            ch.astInfo.altType = new AstType(curRule.retType, "Alt" + id);
            var altName = altVar(ch);
            if (target == Lang.CPP) {
                altName = cppName(curRule.retType.toString(), altName);
            }
            ch.astInfo.varName = altName;
            ch.astInfo.outerVar = outer;
            outer = ch.astInfo.varName;
            outerCls = ch.astInfo.altType;
            ch.accept(this, null);
        }
        return null;
    }

    @Override
    public Void visitFactored(Factored factored, Void arg) {
        //a factor argument placeholder behaves like a name
        factored.astInfo.outerVar = outer;
        factored.astInfo.varName = getVarName(factored.original);
        factored.astInfo.nodeType = new AstType(factored.original.isToken ? tree.options.tokenClass : factored.original.name);
        return null;
    }

    @Override
    public Void visitName(Name name, Void arg) {
        name.astInfo.outerVar = outer;
        name.astInfo.nodeType = new AstType(name.isToken ? tree.options.tokenClass : name.name);
        name.astInfo.varName = getVarName(name);
        return null;
    }

    @Override
    public Void visitRegex(Regex regex, Void arg) {
        Name ch = regex.node.asName();
        regex.astInfo.outerVar = outer;
        regex.astInfo.varName = getVarName(ch);
        //ch doesn't have varName
        ch.astInfo.outerVar = outer;
        ch.astInfo.varName = regex.astInfo.varName;
        ch.astInfo.nodeType = new AstType(ch.isToken ? tree.options.tokenClass : ch.name);
        ch.astInfo.isInLoop = regex.isStar() || regex.isPlus();
        return null;
    }

    String getVarName(Name name) {
        if (name.astInfo.varName != null) return name.astInfo.varName;
        int i = varCount.get(outerCls.toString(), name.name);
        var res = i == 1 ? name.name : name.name + i;
        if (target == Lang.CPP) {
            res = cppName(outerCls.toString(), res);
        }
        return res;
    }

    //avoid member names that hide a class/type in c++
    String cppName(String scope, String base) {
        String res = base;
        var used = usedNames.computeIfAbsent(scope, k -> new HashSet<>());
        while (reservedNames.contains(res) || res.matches("Alt\\d+") || !used.add(res)) {
            res += "_";
        }
        return res;
    }

    String altVar(Node ch) {
        if (ch.isName()) {
            return ch.asName().name;
        } else if (ch.isSequence() && ch.asSequence().size() == 1 && !ch.asSequence().get(0).isEpsilon()) {
            return ItemSetBase.sym(ch.asSequence().get(0)).name;
        } else {
            return ch.astInfo.altType.name.toLowerCase();
        }
    }
}
