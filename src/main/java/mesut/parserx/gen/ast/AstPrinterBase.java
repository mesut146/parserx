package mesut.parserx.gen.ast;

import mesut.parserx.gen.CodeWriter;
import mesut.parserx.gen.Options;
import mesut.parserx.nodes.*;

//shared toString printer generation for generated ast classes
public abstract class AstPrinterBase extends BaseVisitor<Void, Void> {
    protected CodeWriter w;
    protected Options options;
    protected String ruleName;
    protected String altName;
    int cur = 0;
    boolean nonEmpty = false;

    protected AstPrinterBase(CodeWriter w, Options options) {
        this.w = w;
        this.options = options;
    }

    public void writePrinter(String ruleName, Node rhs, boolean isAlt) {
        writePrinter(ruleName, null, rhs, isAlt);
    }

    public void writePrinter(String ruleName, String altName, Node rhs, boolean isAlt) {
        this.ruleName = ruleName;
        this.altName = altName;
        beginMethod(isAlt, rhs);
        rhs.accept(this, null);
        endMethod(isAlt);
    }

    protected abstract void beginMethod(boolean isAlt, Node rhs);

    protected abstract void endMethod(boolean isAlt);

    protected abstract void printToken(String expr);

    protected abstract void printRule(String expr);

    protected abstract void printAltField(Node alt);

    protected abstract void beginSequence();

    protected abstract void writeSeparatorCheck();

    protected abstract String optionalCondition(String v);

    protected abstract String listCondition(String v);

    protected abstract String listAccess(String v);

    protected abstract void writeListBegin();

    protected abstract void writeListEnd();

    protected abstract void writeListSeparator(String v);

    protected abstract void writeFirstFalse();

    @Override
    public Void visitFactored(Factored factored, Void arg) {
        printByType(factored.astInfo.varName, factored.original.isToken);
        return null;
    }

    @Override
    public Void visitName(Name name, Void arg) {
        if (cur > 0) {
            writeSeparatorCheck();
        }
        printByType(name.astInfo.varName, name.isToken);
        return null;
    }

    void printByType(String expr, boolean isToken) {
        if (isToken) {
            printToken(expr);
        } else {
            printRule(expr);
        }
    }

    @Override
    public Void visitSequence(Sequence s, Void arg) {
        nonEmpty = false;
        int backup = cur;
        cur = 0;
        beginSequence();
        for (int i = 0; i < s.size(); i++) {
            Node ch = s.get(i);
            ch.accept(this, null);
            cur++;
            if (ch.isName() && i < s.size() - 1) {
                if (!nonEmpty) {//is already set
                    writeFirstFalse();
                }
                nonEmpty = true;
            }
        }
        cur = backup;
        return null;
    }

    @Override
    public Void visitRegex(Regex regex, Void arg) {
        var name = regex.node.asName();
        var v = name.astInfo.varName;
        if (regex.isOptional()) {
            w.append("if(%s){", optionalCondition(v));
            name.accept(this, null);
            writeFirstFalse();
            w.append("}");
        } else {
            w.append("if(%s){", listCondition(v));
            if (cur > 0) {
                writeSeparatorCheck();
            }
            writeListBegin();
            w.append("for(int i = 0;i < %s.size();i++){", v);
            printByType(listAccess(v), name.isToken);
            writeListSeparator(v);
            w.append("}");
            writeListEnd();
            writeFirstFalse();
            w.append("}");
        }
        return null;
    }

    @Override
    public Void visitOr(Or or, Void arg) {
        for (int i = 0; i < or.size(); i++) {
            if (i == 0) {
                w.append("if(which == 1){");
            } else {
                w.append("else if(which == %d){", i + 1);
            }
            Node ch = or.get(i);
            if (!ch.isEpsilon()) {
                printAltField(ch);
            }
            w.append("}");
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
