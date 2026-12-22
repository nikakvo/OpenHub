package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import javax.xml.parsers.DocumentBuilderFactory;

/** Every Matrix color has all its parts, in the order of the setting, and reads well on black. */
public class MatrixColorTest {

    private static NodeList read(String tag) throws Exception {
        File dir = new File("src/main/res/values");
        if (!dir.exists()) dir = new File("app/src/main/res/values");
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(dir, "matrix_colors.xml"))
                .getElementsByTagName(tag);
    }

    private static Map<String, String> colors() throws Exception {
        Map<String, String> colors = new HashMap<>();
        NodeList list = read("color");
        for (int i = 0; i < list.getLength(); i++) {
            Element color = (Element) list.item(i);
            colors.put(color.getAttribute("name"), color.getTextContent());
        }
        return colors;
    }

    private static double light(String color) {
        int rgb = Integer.parseInt(color.substring(color.length() - 6), 16);
        double[] parts = {(rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0};
        for (int i = 0; i < 3; i++) {
            parts[i] = parts[i] <= 0.03928 ? parts[i] / 12.92 : Math.pow((parts[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * parts[0] + 0.7152 * parts[1] + 0.0722 * parts[2];
    }

    private static double contrast(String a, String b) {
        double x = light(a) + 0.05;
        double y = light(b) + 0.05;
        return Math.max(x, y) / Math.min(x, y);
    }

    @Test
    public void theArrayFollowsTheOrderOfTheSetting() throws Exception {
        NodeList items = ((Element) read("array").item(0)).getElementsByTagName("item");
        assertEquals(MatrixColor.COLORS.length, items.getLength());
        for (int i = 0; i < items.getLength(); i++) {
            assertEquals("@color/mx_" + MatrixColor.COLORS[i] + "_accent", items.item(i).getTextContent());
        }
    }

    /** The setting finds a color by its value, so no two may be the same. */
    @Test
    public void allAccentsDiffer() throws Exception {
        Map<String, String> colors = colors();
        Set<String> seen = new HashSet<>();
        for (String name : MatrixColor.COLORS) assertTrue(name, seen.add(colors.get("mx_" + name + "_accent")));
    }

    @Test
    public void textsAreReadable() throws Exception {
        Map<String, String> colors = colors();
        for (String name : MatrixColor.COLORS) {
            String mx = "mx_" + name + "_";
            String card = colors.get(mx + "card");
            for (String part : new String[]{"accent", "secondary", "bright", "text"}) {
                assertTrue(mx + part, contrast(colors.get(mx + part), card) >= 7);
            }
            assertTrue(mx + "button", contrast(colors.get(mx + "button"), "#FFFFFF") >= 4.5);
        }
    }

    @Test
    public void everyStyleHasEveryPart() throws Exception {
        NodeList styles = read("style");
        int found = 0;
        for (int i = 0; i < styles.getLength(); i++) {
            Element style = (Element) styles.item(i);
            if (!style.getAttribute("name").startsWith("MatrixColor.")) continue;
            String name = MatrixColor.COLORS[found++];
            assertEquals("MatrixColor." + name.replace("_", ""), "MatrixColor."
                    + style.getAttribute("name").substring(12).toLowerCase(java.util.Locale.ROOT));
            NodeList items = style.getElementsByTagName("item");
            assertEquals(name, 17, items.getLength());
            for (int j = 0; j < items.getLength(); j++) {
                String value = items.item(j).getTextContent();
                if (value.startsWith("@color/")) assertTrue(value, value.startsWith("@color/mx_" + name + "_"));
            }
        }
        assertEquals(MatrixColor.COLORS.length, found);
    }

    @Test
    public void anUnknownColorIsGreen() {
        assertEquals(0, MatrixColor.indexOf(null));
        assertEquals(0, MatrixColor.indexOf("from a newer version"));
        assertEquals("blue", MatrixColor.COLORS[MatrixColor.indexOf("blue")]);
    }
}
