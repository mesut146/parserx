package mesut.parserx.gen;

import mesut.parserx.utils.UnicodeUtils;

import java.util.List;

//shared helpers for emitting generated code data
public class CodeUtils {
    //compress boolean bits to integers
    public static int[] makeIntArr(boolean[] arr) {
        int[] res = new int[arr.length / 32 + 1];
        int pos = 0;
        int cur;
        for (int start = 0; start < arr.length; start += 32) {
            cur = 0;
            for (int j = 0; j < 32 && start + j < arr.length; j++) {
                int bit = arr[start + j] ? 1 : 0;
                cur |= bit << j;
            }
            res[pos++] = cur;
        }
        return res;
    }

    public static String writeIntArr(int[] arr) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append(arr[i]);
        }
        return sb.toString();
    }

    public static String makeOctal(int val) {
        if (val <= 255) {
            return "\\" + Integer.toOctalString(val);
        }
        return UnicodeUtils.escapeUnicode(val);
    }

    public static String joinInts(List<Integer> data, String sep) {
        var sb = new StringBuilder();
        for (int i = 0; i < data.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(data.get(i));
        }
        return sb.toString();
    }

    //join with a line break every `perLine` items
    public static String joinInts(List<Integer> data, String sep, int perLine) {
        var sb = new StringBuilder();
        for (int i = 0; i < data.size(); i++) {
            if (i > 0) sb.append(sep);
            if (i > 0 && i % perLine == 0) sb.append("\n");
            sb.append(data.get(i));
        }
        return sb.toString();
    }
}
