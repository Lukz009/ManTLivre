package mantlivre.data

import android.content.Context
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.cash.sqldelight.db.SqlDriver
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteConfiguration
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDatabaseType
import com.eygraber.sqldelight.androidx.driver.AndroidxSqliteDriver
import com.eygraber.sqldelight.androidx.driver.FileProvider
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** The fork's own database, kept apart from the upstream one so their migrations never collide (TD-003). */
@ContributesTo(AppScope::class)
@BindingContainer
object MantlivreDatabaseBindings {

    @Provides
    @SingleIn(AppScope::class)
    @Named(DRIVER_NAME)
    fun providesMantlivreSqlDriver(context: Context): SqlDriver {
        return AndroidxSqliteDriver(
            driver = BundledSQLiteDriver(),
            databaseType = AndroidxSqliteDatabaseType.FileProvider(context, "mantlivre.db"),
            schema = MantlivreDatabase.Schema,
            configuration = AndroidxSqliteConfiguration(),
        )
    }

    @Provides
    @SingleIn(AppScope::class)
    fun providesMantlivreDatabase(@Named(DRIVER_NAME) driver: SqlDriver): MantlivreDatabase {
        return MantlivreDatabase(driver)
    }

    private const val DRIVER_NAME = "mantlivre"
}
