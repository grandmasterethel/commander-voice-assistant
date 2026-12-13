// Test helper only: posts made-up notifications so "read my notifications" can be tested
// inside the test profile. Never installed on a real phone profile.
plugins { id("com.android.application") }

android {
    namespace = "app.errand.testpost"
    compileSdk = 37
    defaultConfig {
        applicationId = "app.errand.testpost"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
    }
}
