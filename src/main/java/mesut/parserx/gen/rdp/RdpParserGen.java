package mesut.parserx.gen.rdp;

import mesut.parserx.gen.Lang;
import mesut.parserx.gen.ast.AstGen;
import mesut.parserx.gen.lldfa.GroupHoister;
import mesut.parserx.nodes.Tree;

import java.io.IOException;

//ordered-choice backtracking recursive descent parser backend.
//kept separate from the existing LL decision-table pipeline.
public class RdpParserGen {

    public static void gen(Tree tree, Lang target) throws IOException {
        tree.prepare();
        new GroupHoister(tree).normalize();
        AstGen.gen(tree, target);
        if (target == Lang.JAVA) {
            new RdpCodeGenJava(tree).gen();
        } else if (target == Lang.CPP) {
            new RdpCodeGenCpp(tree).gen();
        } else {
            throw new RuntimeException("not yet");
        }
    }
}
