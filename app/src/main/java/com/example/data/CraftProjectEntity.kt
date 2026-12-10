package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "craft_projects")
data class CraftProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val targetIdentifier: String,
    val targetKind: String,
    val modeUsed: String,
    val targetStack: String,
    val evidenceJson: String,
    val studySpecJson: String?,
    val buildOutputJson: String?,
    val checkReportJson: String?,
    val unknownsJson: String? = null,
    val fidelityScore: Int?,
    val createdAt: Long,
    val updatedAt: Long
)
