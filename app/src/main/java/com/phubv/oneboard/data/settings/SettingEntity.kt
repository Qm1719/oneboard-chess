package com.phubv.oneboard.data.settings

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Table `setting`: key and text value (api.md §5). Keys: `move_sounds`, `show_legal_moves`, `default_level`. */
@Entity(tableName = "setting")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)
