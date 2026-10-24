package com.unis.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AppSearchPolicyTest {
    @Test
    public void normalizesAppNamesInNativeScripts() {
        assertEquals("ఫోన్ పే", AppSearchPolicy.key("ఫోన్-పే"));
        assertEquals("गूगल प्ले", AppSearchPolicy.key("गूगल प्ले"));
        assertEquals("வாட்ஸ்அப்", AppSearchPolicy.key("வாட்ஸ்அப்"));
    }

    @Test
    public void removesEnglishLaunchWordsWithoutDroppingNativeName() {
        assertEquals("गूगल प्ले", AppSearchPolicy.normalizeQuery("Open गूगल प्ले app"));
        assertEquals("ఫోన్ పే", AppSearchPolicy.normalizeQuery("Please open ఫోన్ పే"));
    }
}
