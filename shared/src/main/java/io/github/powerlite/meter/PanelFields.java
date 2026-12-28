package io.github.powerlite.meter;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.regex.Pattern;

/** Restrict Android UI test observations to the Chinese Power dashboard. */
public final class PanelFields {
    private static final String HOME = "com.dji.home";
    private static final Pattern ALLOWED = Pattern.compile(
        "DJI Power 1000 V2|已连接|总输入|总输出|AC|USB|SDC|剩余可用时间|预计充满时间|"
        + "\\d{1,3}%|-?\\d{1,3}(?:\\.\\d)?°[CF]|(?:--|\\d{1,4}) W|\\d{1,3} h \\d{1,2} min");

    private PanelFields() {}

    public static ArrayList<String> read(AccessibilityNodeInfo root) {
        ArrayList<String> fields = new ArrayList<>();
        visit(root, fields, 0);
        if (!fields.contains("DJI Power 1000 V2") || !fields.contains("已连接")
                || fields.contains("总输入") == fields.contains("总输出")) fields.clear();
        return fields;
    }

    private static void visit(AccessibilityNodeInfo node, ArrayList<String> fields, int depth) {
        if (node == null || node.isPassword() || node.isEditable() || depth > 40
                || !HOME.equals(node.getPackageName())) return;
        if (node.isVisibleToUser()) {
            CharSequence text = node.getText();
            if (text == null) text = node.getContentDescription();
            if (text != null && text.length() < 80) {
                for (String part : text.toString().split("\n")) {
                    String value = part.trim();
                    if (ALLOWED.matcher(value).matches()) fields.add(value);
                }
            }
        }
        for (int i=0; i<node.getChildCount(); i++) visit(node.getChild(i), fields, depth+1);
    }
}
