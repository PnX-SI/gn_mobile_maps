# gn_mobile_maps

Small Android Map library based on [osmdroid](http://osmdroid.github.io/osmdroid/index.html).
* `maps`: The library itself
* `mountpoint`: Manage all available internal and external mount points on device
* `app`: Demo app

See [settings documentation](/maps-settings).

Support at least Android 6 (API 23).

## MapLibre base layers

The layer selection dialog allows one online base layer and multiple embedded tiles layers
(`.mbtiles` or `.pmtiles`) to be selected together. The online layer is always drawn below the
selected embedded layers. Embedded layers are drawn in settings order, with later layers on top;
all resolved files of each selected layer are included. Disabling online layers leaves the
embedded layers visible. Selected local GeoJSON layers (`.geojson` or `.json`) are drawn above all
tile layers, in settings order. Their display style is controlled by the layer's `style` settings.
Only PMTiles v3 files are supported; configured layers containing files with unsupported versions
or invalid headers are shown as unavailable, and adding such a file through the document picker is rejected.
When no style is configured, vector layers use dark gray 4-pixel strokes for lines and polygon
outlines, a dark gray polygon fill at 20% opacity, and unfilled points with a dark gray 4-pixel outline.
Explicit `style` settings override these defaults.

Adding a local layer through the document picker automatically fits the camera to its extent
with a 32 dp margin, after the layer's style has loaded. GeoJSON extents are computed from geometry
coordinates; MBTiles use `metadata.bounds`, and PMTiles use the v3 header bounds. Existing camera
limits still apply. Regular layer selection and restoration do not trigger this adjustment.
If the extent is missing or invalid, the camera remains unchanged and a warning is logged.

⚠ GeoJSON sources are read in full into memory before they are passed to MapLibre... This is intended
for small datasets, large files can increase memory usage and slow down loading and rendering.
Consider simplifying or filtering large datasets before using them. Although MapLibre supports
vector tiles, this module does not currently render local MVT sources or convert GeoJSON to tiles.

## Shared preferences

`maps-settings` provides the common map, permissions and storage XML resources and
`fr.geonature.maps.util.PreferencesUtils`. Each application owns its settings activity, its
`PreferenceFragmentCompat`, its arguments and its application-specific preferences.

```kotlin
override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
    PreferencesUtils.loadPreferences(this)
    addPreferencesFromResource(R.xml.preferences_about)
}

override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Read mapSettings from your application's fragment arguments.
    PreferencesUtils.configurePreferences(this, mapSettings)
    // Configure application-specific entries, such as the version summary, here.
}
```

Loading and configuration are separate: applications can also load the shared XML resources
`preferences_map`, `preferences_permissions` and `preferences_storage` individually to interleave
them with their own sections. Configuration sets up common entries present in the screen.
Map preferences use the same stored keys for osmdroid and MapLibre; missing values are initialized
from `MapSettings` without overwriting existing user choices. Application version, server, dataset
and observer logic remains in the application, not in the helper.

## Full Build

A full build can be executed with the following command:

```bash
./gradlew clean assembleDebug
```

## Import the Library

### 1. Configure Gradle

Add your GitHub username and the generated token to your global `local.properties` file (located at
`~/local.properties`):
```
gpr.user=YOUR_GITHUB_USERNAME
gpr.key=YOUR_PERSONAL_ACCESS_TOKEN
```

### 2. Configure the GitHub Packages repository

Add the GitHub Packages Maven repository to your project's `settings.gradle` (or `settings.gradle.kts`):

**Groovy DSL (`settings.gradle`)**

```groovy
def localProperties = new Properties().tap {
   if (file("local.properties").exists()) {
      it.load(file("local.properties").newInputStream())
   }
}

dependencyResolutionManagement {
    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/PnX-SI/gn_mobile_maps")
            credentials {
                username = localProperties.getProperty("gpr.user") ?: System.getenv("USERNAME")
                password = localProperties.getProperty("gpr.key") ?: System.getenv("TOKEN")
            }
        }
    }
}
```

**Kotlin DSL (`settings.gradle.kts`)**

```kotlin
dependencyResolutionManagement {
    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/PnX-SI/gn_mobile_maps")
            credentials {
                username = providers.gradleProperty("gpr.user").orNull ?: System.getenv("USERNAME")
                password = providers.gradleProperty("gpr.key").orNull ?: System.getenv("TOKEN")
            }
        }
    }
}
```

### 3. Add the dependency

Add the following dependency to your module's `build.gradle` (or `build.gradle.kts`):

**Groovy DSL (`build.gradle`)**

```groovy
dependencies {
    implementation 'fr.geonature:maps:<version>'
}
```

**Kotlin DSL (`build.gradle.kts`)**

```kotlin
dependencies {
    implementation("fr.geonature:maps:<version>")
}
```

> The `maps` module transitively depends on `fr.geonature:mountpoint`. It will be resolved
> automatically. If you need the `mountpoint` utilities independently, you can also declare:
> ```groovy
> implementation 'fr.geonature:mountpoint:<version>'
> ```

### 4. Hilt setup

The library uses [Hilt](https://dagger.dev/hilt/) for dependency injection. Make sure your application
class is annotated with `@HiltAndroidApp` and that the Hilt plugin is applied to your module:

**`build.gradle` (module)**

```groovy
plugins {
    id 'com.google.dagger.hilt.android' version '2.55' apply false
    id 'com.google.devtools.ksp'
}

dependencies {
    implementation 'com.google.dagger:hilt-android:2.55'
    ksp 'com.google.dagger:hilt-android-compiler:2.55'
}
```

---

## Configure GitHub Packages Access

To publish or consume packages from GitHub Packages, we need to authenticate using a Personal Access
Token (PAT).
1. **Generate a Personal Access Token (PAT):**
   * Go to GitHub Settings > Developer settings > Personal access tokens > Tokens (classic).
   * Generate a new token with the `write:packages` (for publishing) and `read:packages` (for downloading)
     scopes.
2. **Configure Gradle:**
   * Add your GitHub username and the generated token to your global `local.properties` file (located
     at `~/local.properties`):
    ```
    gpr.user=YOUR_GITHUB_USERNAME
    gpr.key=YOUR_PERSONAL_ACCESS_TOKEN
    ```

## Publish Android Libraries

Once authenticated, we can publish the library modules to the GitHub Package Registry.
Run the following command in the terminal:

```bash
./gradlew clean assembleRelease publish
```

This command will build the release version of the libraries (`maps`, `mountpoint`) and upload the
artifacts (AARs, POMs) to the configured repository.