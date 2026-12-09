package fr.geonature.maps.sample.ui.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import fr.geonature.maps.settings.MapSettings

/**
 * Global settings.
 *
 * @author S. Grimault
 * @see PreferencesFragment
 */
class PreferencesActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val mapSettings: MapSettings? = IntentCompat.getParcelableExtra(
            intent,
            EXTRA_MAP_SETTINGS,
            MapSettings::class.java
        )

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(
                    android.R.id.content,
                    PreferencesFragment.newInstance(
                        mapSettings
                    )
                )
                .commit()
        }
    }

    override fun finish() {
        setResult(RESULT_OK)
        super.finish()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                finish()
                true
            }

            else -> super.onOptionsItemSelected(item)
        }
    }

    companion object {

        private const val EXTRA_MAP_SETTINGS = "extra_map_settings"

        fun newIntent(
            context: Context,
            mapSettings: MapSettings? = null
        ): Intent {
            return Intent(
                context,
                PreferencesActivity::class.java
            ).apply {
                putExtra(
                    EXTRA_MAP_SETTINGS,
                    mapSettings
                )
            }
        }
    }
}
