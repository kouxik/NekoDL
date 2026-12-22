package dev.nekodl

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdatesTest {
    @Test fun comparesComponentsNumerically() {
        assertEquals(UpdateResult.New("0.1.10"), compareRelease("0.1.9", "v0.1.10"))
        assertEquals(UpdateResult.New("1.0.0"), compareRelease("0.19.97", "1.0.0"))
        assertEquals(UpdateResult.Current, compareRelease("0.2.0", "v0.1.90"))
        assertEquals(UpdateResult.Current, compareRelease("0.2.0", "v0.2.0"))
    }

    @Test fun rejectsUntrustedTags() {
        for (tag in listOf("v3", "v1.2.3-rc1", "1.2.3/path", "01.2.3", "1.0.-1",
            "1.0.2147483648", "https://example.com/1.2.3", "1.2.3\n"))
            assertEquals(UpdateResult.Failed, compareRelease("0.1.21", tag))
    }

    @Test fun exactDestinations() {
        assertEquals("https://buymeacoffee.com/kouxik", AppLink.SUPPORT.address)
        assertEquals("https://github.com/kouxik", AppLink.PROFILE.address)
        assertEquals("https://github.com/kouxik/NekoDL", AppLink.REPOSITORY.address)
        assertEquals(AppLink.REPOSITORY.address + "/releases/latest", AppLink.RELEASE.address)
    }
}
