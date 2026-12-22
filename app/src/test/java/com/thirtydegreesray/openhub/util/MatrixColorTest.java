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
    public void theArraysFollowTheOrderOfTheSetting() throws Exception {
        NodeList arrays = read("array");
        String[] parts = {"_accent", "_bright"};
        assertEquals(parts.length, arrays.getLength());
        for (int k = 0; k < parts.length; k++) {
            NodeList items = ((Element) arrays.item(k)).getElementsByTagName("item");
            assertEquals(MatrixColor.COLORS.length, items.getLength());
            for (int i = 0; i < items.getLength(); i++) {
                assertEquals("@color/mx_" + MatrixColor.COLORS[i] + parts[k], items.item(i).getTextContent());
            }
        }
    }

    /** The setting finds a color by its value, so no two in a row may be the same. */
    @Test
    public void theColorsOfARowDiffer() throws Exception {
        Map<String, String> colors = colors();
        for (String part : new String[]{"_accent", "_bright"}) {
            Set<String> seen = new HashSet<>();
            for (String name : MatrixColor.COLORS) assertTrue(name + part, seen.add(colors.get("mx_" + name + part)));
        }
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
        everyStyleHas("MatrixColor.", 13);
        everyStyleHas("RainColor.", 7);
    }

    private static void everyStyleHas(String group, int parts) throws Exception {
        NodeList styles = read("style");
        int found = 0;
        for (int i = 0; i < styles.getLength(); i++) {
            Element style = (Element) styles.item(i);
            if (!style.getAttribute("name").startsWith(group)) continue;
            String name = MatrixColor.COLORS[found++];
            assertEquals(name.replace("_", ""), style.getAttribute("name").substring(group.length())
                    .toLowerCase(java.util.Locale.ROOT));
            NodeList items = style.getElementsByTagName("item");
            assertEquals(group + name, parts, items.getLength());
            for (int j = 0; j < items.getLength(); j++) {
                String value = items.item(j).getTextContent();
                if (value.startsWith("@color/")) assertTrue(value, value.startsWith("@color/mx_" + name + "_"));
            }
        }
        assertEquals(group, MatrixColor.COLORS.length, found);
    }

    @Test
    public void anUnknownColorIsGreen() {
        assertEquals(0, MatrixColor.indexOf(null));
        assertEquals(0, MatrixColor.indexOf("from a newer version"));
        assertEquals("blue", MatrixColor.COLORS[MatrixColor.indexOf("blue")]);
    }
}
