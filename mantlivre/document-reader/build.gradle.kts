plugins {
    alias(mihonx.plugins.android.library)
    alias(mihonx.plugins.spotless)
}

android {
    namespace = "mantlivre.documentreader"
}

// Readium only reads EPUB here; its LCP and PDF adapters are left out (TD-007).
val readiumVersion = "3.4.0"

dependencies {
    api("org.readium.kotlin-toolkit:readium-shared:$readiumVersion")
    api("org.readium.kotlin-toolkit:readium-streamer:$readiumVersion")
    api("org.readium.kotlin-toolkit:readium-navigator:$readiumVersion")
}
