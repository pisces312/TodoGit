package com.pisces312.todogit.data.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import com.pisces312.todogit.CommonIgnoredOnParcel
import com.pisces312.todogit.CommonParcelable
import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.NO_ORDER
import com.pisces312.todogit.data.Redacted
import com.pisces312.todogit.data.UUIDHelper

@CommonParcelize
@Serializable
@Entity(
    tableName = "tagdata",
    indices = [Index(value = ["normalized_name"], unique = true)],
)
data class TagData(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id")
    @Transient
    val id: Long? = null,
    @ColumnInfo(name = "remoteId")
    val remoteId: String? = UUIDHelper.newUUID(),
    @Redacted
    @ColumnInfo(name = "name")
    val name: String? = "",
    @ColumnInfo(name = "color")
    val color: Int? = 0,
    @ColumnInfo(name = "tagOrdering")
    val tagOrdering: String? = "[]",
    @ColumnInfo(name = "td_icon")
    val icon: String? = null,
    @ColumnInfo(name = "td_order")
    val order: Int = NO_ORDER,
) : CommonParcelable {
    @Transient
    @CommonIgnoredOnParcel
    @ColumnInfo(name = "normalized_name", defaultValue = "")
    var normalizedName: String = normalize(name)
        internal set

    companion object {
        /** Locale-invariant fold used everywhere the normalized name is computed. */
        fun normalize(name: String?): String = (name ?: "").trim().lowercase()
    }
}

fun TagData.isSyncable(): Boolean = id != null && remoteId != null && !name.isNullOrBlank()

fun normalizeColor(color: Int?): Int? = color?.takeIf { it != 0 }

fun normalizeIcon(icon: String?): String? = icon?.takeIf { it.isNotBlank() }
