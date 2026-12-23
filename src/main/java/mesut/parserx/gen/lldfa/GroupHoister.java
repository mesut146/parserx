package mesut.parserx.gen.lldfa;

import mesut.parserx.gen.AstType;
import mesut.parserx.nodes.*;

//simplify a little for llrec
public class GroupHoister extends Transformer {

    int groupCount = 1;

    public GroupHoister(Tree tree) {
        super(tree);
    }

    public void normalize() {
        for (int i = 0; i < tree.rules.size(); i++) {
            groupCount = 1;
            //newly hoisted rules are transformed immediately in visitGroup
            transformRule(tree.rules.get(i));
        }
    }

    @Override
    public Node visitGroup(Group node, Void parent) {
        var cls = curRule.baseName() + "g" + groupCount;
        var tmp = new RuleDecl(cls, node.node);
        tmp.retType = new AstType(tree.options.astClass, cls);
        tree.addRuleBelow(tmp, curRule);

        var ref = tmp.ref.copy();
        ref.astInfo = node.astInfo.copy();
        if (node.astInfo.varName != null) {
            ref.astInfo.varName = node.astInfo.varName;
        } else {
            ref.astInfo.varName = "g" + groupCount;
        }
        groupCount++;
        tmp.rhs = transformNode(tmp.rhs, null);
        return ref;
    }
}
