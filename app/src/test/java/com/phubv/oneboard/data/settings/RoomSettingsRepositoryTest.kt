package com.phubv.oneboard.data.settings

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class FakeSettingDao : SettingDao {
    val rows = MutableStateFlow<List<SettingEntity>>(emptyList())
    var failWith: Exception? = null

    override fun observeAll(): Flow<List<SettingEntity>> = kotlinx.coroutines.flow.flow {
        rows.collect {
            failWith?.let { e -> throw e }
            emit(it)
        }
    }

    override suspend fun upsert(setting: SettingEntity) {
        failWith?.let { throw it }
        rows.value = rows.value.filter { it.key != setting.key } + setting
    }
}

// AC-11: defaults, persistence through a (fake) DAO, bad stored values.
class RoomSettingsRepositoryTest {
    private val dao = FakeSettingDao()
    private val repo = RoomSettingsRepository(dao)

    @Test
    fun defaultsApplyUntilSomethingIsStored() = runTest {
        assertEquals(Settings(moveSounds = true, showLegalMoves = true, defaultLevel = 3), repo.observe().first())
    }

    @Test
    fun eachChangeIsStoredAndObserved() = runTest {
        repo.setMoveSounds(false)
        repo.setShowLegalMoves(false)
        repo.setDefaultLevel(7)
        assertEquals(Settings(moveSounds = false, showLegalMoves = false, defaultLevel = 7), repo.observe().first())
    }

    @Test
    fun aValueSurvivesANewRepositoryOnTheSameStorage() = runTest {
        repo.setDefaultLevel(5)
        repo.setMoveSounds(false)
        // "Restart": a new repository object over the same rows.
        assertEquals(Settings(moveSounds = false, showLegalMoves = true, defaultLevel = 5), RoomSettingsRepository(dao).observe().first())
    }

    @Test
    fun changingOneSettingKeepsTheOthers() = runTest {
        repo.setDefaultLevel(2)
        repo.setShowLegalMoves(false)
        assertEquals(2, repo.observe().first().defaultLevel)
        assertEquals(false, repo.observe().first().showLegalMoves)
        assertEquals(2, dao.rows.value.size) // two keys stored, one row each
    }

    @Test
    fun aLevelOutsideOneToEightIsRejectedAndNotStored() = runTest {
        assertEquals(Result.Err(AppError.Unknown), repo.setDefaultLevel(0))
        assertEquals(Result.Err(AppError.Unknown), repo.setDefaultLevel(9))
        assertEquals(emptyList<SettingEntity>(), dao.rows.value)
    }

    @Test
    fun unreadableStoredValuesFallBackToTheDefaults() = runTest {
        dao.rows.value = listOf(
            SettingEntity("move_sounds", "maybe"),
            SettingEntity("show_legal_moves", ""),
            SettingEntity("default_level", "99"),
        )
        assertEquals(Settings(), repo.observe().first())
        dao.rows.value = listOf(SettingEntity("default_level", "abc"))
        assertEquals(3, repo.observe().first().defaultLevel)
    }

    @Test
    fun aStorageFailureOnWriteIsAnErrorNotACrash() = runTest {
        dao.failWith = IllegalStateException("disk full")
        assertEquals(Result.Err(AppError.Unknown), repo.setMoveSounds(false))
    }

    @Test
    fun aStorageFailureOnReadShowsTheDefaults() = runTest {
        dao.failWith = IllegalStateException("db closed")
        assertEquals(Settings(), repo.observe().first())
    }
}
