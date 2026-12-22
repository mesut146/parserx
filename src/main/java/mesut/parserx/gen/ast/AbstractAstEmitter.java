package mesut.parserx.gen.ast;

import mesut.parserx.gen.AstInfo;
import mesut.parserx.gen.Options;
import mesut.parserx.nodes.*;

//shared ast class/field model traversal, language backends provide the syntax
public abstract class AbstractAstEmitter extends BaseVisitor<Void, Void> {
    protected Tree tree;
    protected Options options;
    protected RuleDecl curDecl;
    protected String curRule;

    protected AbstractAstEmitter(Tree tree) {
        this.tree = tree;
        this.options = tree.options;
    }

    public void emit() {
        start();
        for (var decl : tree.rules) {
            emitRule(decl);
        }
        end();
    }

    protected abstract void start();

    protected abstract void end();

    protected abstract void ruleStart(RuleDecl decl);

    protected abstract void ruleFieldsEnd(RuleDecl decl);

    protected abstract void altStart(RuleDecl decl, Node alt);

    protected abstract void altEnd(RuleDecl decl, Node alt);

    protected abstract void ruleEnd(RuleDecl decl);

    protected abstract void field(AstInfo info);

    protected abstract void listField(AstInfo info);

    protected abstract void whichField();

    protected abstract void altField(AstInfo info);

    void emitRule(RuleDecl decl) {
        curDecl = decl;
        curRule = decl.baseName();
        ruleStart(decl);
        decl.rhs.accept(this, null);
        ruleFieldsEnd(decl);
        if (decl.rhs.isOr()) {
            for (var ch : decl.rhs.asOr()) {
                if (ch.isEpsilon()) continue;
                altStart(decl, ch);
                ch.accept(this, null);
                altEnd(decl, ch);
            }
        }
        ruleEnd(decl);
    }

    @Override
    public Void visitName(Name name, Void arg) {
        field(name.astInfo);
        return null;
    }

    @Override
    public Void visitFactored(Factored factored, Void arg) {
        field(factored.astInfo);
        return null;
    }

    @Override
    public Void visitRegex(Regex regex, Void arg) {
        if (regex.isOptional()) {
            regex.node.accept(this, arg);
        } else {
            listField(regex.node.astInfo);
        }
        return null;
    }

    @Override
    public Void visitOr(Or or, Void arg) {
        whichField();
        for (var ch : or) {
            if (ch.isEpsilon()) continue;
            altField(ch.astInfo);
        }
        return null;
    }

    @Override
    public Void visitSequence(Sequence seq, Void arg) {
        for (var ch : seq) {
            ch.accept(this, arg);
        }
        return null;
    }

    @Override
    public Void visitGroup(Group group, Void arg) {
        return group.node.accept(this, arg);
    }

    @Override
    public Void visitEpsilon(Epsilon epsilon, Void arg) {
        return null;
    }
}
