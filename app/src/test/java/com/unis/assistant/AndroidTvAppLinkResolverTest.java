package com.unis.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class AndroidTvAppLinkResolverTest {
    @Test
    public void resolvesYouTubeVoicePhrasesToTvPackage() {
        assertEquals("market://launch?id=com.google.android.youtube.tv",
                AndroidTvAppLinkResolver.resolve("open YouTube on TV"));
    }

    @Test
    public void resolvesCommonTvAppAliases() {
        assertEquals("market://launch?id=com.netflix.ninja",
                AndroidTvAppLinkResolver.resolve("launch Netflix"));
        assertEquals("market://launch?id=com.amazon.amazonvideo.livingroom",
                AndroidTvAppLinkResolver.resolve("start Prime Video app"));
        assertEquals("market://launch?id=com.google.android.youtube.tv",
                AndroidTvAppLinkResolver.resolve("open the YouTube app"));
    }

    @Test
    public void resolvesExplicitPackageNamesAndRejectsUnknownLabels() {
        assertEquals("market://launch?id=org.example.tv",
                AndroidTvAppLinkResolver.resolve("open package org.example.tv"));
        assertEquals("market://launch?id=org.example.tv",
                AndroidTvAppLinkResolver.resolve("open package org example tv"));
        assertNull(AndroidTvAppLinkResolver.resolve("open an unlisted app"));
    }
}
