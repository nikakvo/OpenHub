package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;

import javax.xml.parsers.DocumentBuilderFactory;

/** What the user chose in a form (repository, branch, license) is shown whole, never cut. */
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
}
