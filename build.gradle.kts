// Root build file. Heavy native work (FFmpeg/libmpv) is never done here:
// see .github/workflows/native-deps.yml and scripts/collect-native-libs.sh.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
