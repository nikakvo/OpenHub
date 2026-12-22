package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;

import javax.xml.parsers.DocumentBuilderFactory;

/** Long names: a choice in a form is shown whole, and a badge beside a name keeps its place. */
public class FormChoicesTest {

    private static final String[] CUTS = {"android:maxLines", "android:lines", "android:singleLine", "android:ellipsize"};

    private static NodeList read(String file, String tag) throws Exception {
        File dir = new File("src/main/res");
        if (!dir.exists()) dir = new File("app/src/main/res");
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(dir, file))
                .getElementsByTagName(tag);
    }

    @Test
    public void theStylesDoNotCut() throws Exception {
        NodeList styles = read("values/styles.xml", "style");
        int found = 0;
        for (int i = 0; i < styles.getLength(); i++) {
            Element style = (Element) styles.item(i);
            if (!style.getAttribute("name").startsWith("FormChoice")) continue;
            found++;
            NodeList items = style.getElementsByTagName("item");
            for (int j = 0; j < items.getLength(); j++) {
                for (String cut : CUTS) {
                    assertFalse(style.getAttribute("name") + " " + cut,
                            cut.equals(((Element) items.item(j)).getAttribute("name")));
                }
            }
        }
        assertEquals(5, found);
    }

    @Test
    public void theValuesDoNotCut() throws Exception {
        String[][] values = {
                {"layout/activity_new_pull.xml", "target_text"},
                {"layout/activity_new_pull.xml", "base_text"},
                {"layout/activity_new_pull.xml", "head_text"},
                {"layout/activity_create_repository.xml", "gitignore_text"},
                {"layout/activity_create_repository.xml", "license_text"},
                {"layout/activity_edit_release.xml", "target_text"},
                {"layout/activity_edit_file.xml", "branch_text"}};
        for (String[] value : values) {
            NodeList texts = read(value[0], "TextView");
            boolean found = false;
            for (int i = 0; i < texts.getLength(); i++) {
                Element text = (Element) texts.item(i);
                if (!text.getAttribute("android:id").equals("@+id/" + value[1])) continue;
                found = true;
                for (String cut : CUTS) assertFalse(value[0] + " " + value[1] + " " + cut, text.hasAttribute(cut));
            }
            assertTrue(value[0] + " " + value[1], found);
        }
    }

    /** Without a weight a long tag takes the whole row, and the badge gets one letter per line. */
    @Test
    public void namesGiveWayToBadges() throws Exception {
        String[][] names = {
                {"layout/layout_item_release_feed.xml", "feed_tag"},
                {"layout/layout_item_release.xml", "release_name"},
                {"layout/layout_item_release_classic.xml", "release_name"},
                {"layout/fragment_repo_info.xml", "latest_release_tag"},
                {"layout/activity_workflow_run.xml", "run_status"}};
        for (String[] name : names) {
            NodeList texts = read(name[0], "TextView");
            boolean found = false;
            for (int i = 0; i < texts.getLength(); i++) {
                Element text = (Element) texts.item(i);
                if (!text.getAttribute("android:id").equals("@+id/" + name[1])) continue;
                found = true;
                assertEquals(name[0] + " " + name[1], "1", text.getAttribute("android:layout_weight"));
                for (String cut : CUTS) assertFalse(name[0] + " " + name[1] + " " + cut, text.hasAttribute(cut));
            }
            assertTrue(name[0] + " " + name[1], found);
        }
    }

    /** A number that loses digits is a wrong number: it gets smaller instead. */
    @Test
    public void numbersOnTilesGetSmaller() throws Exception {
        String fit = "com.thirtydegreesray.openhub.ui.widget.FitTextView";
        String[][] tiles = {{"layout/fragment_repo_info.xml", "5"}, {"layout/fragment_profile_info.xml", "4"},
                {"layout/layout_item_diff_line.xml", "2"}};
        for (String[] tile : tiles) {
            NodeList texts = read(tile[0], fit);
            int found = 0;
            for (int i = 0; i < texts.getLength(); i++) {
                String id = ((Element) texts.item(i)).getAttribute("android:id");
                if (id.endsWith("_num_text") || id.endsWith("_no")) found++;
            }
            assertEquals(tile[0], Integer.parseInt(tile[1]), found);
        }
    }
}
