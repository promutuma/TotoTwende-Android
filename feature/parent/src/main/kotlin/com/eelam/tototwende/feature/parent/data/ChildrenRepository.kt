package com.eelam.tototwende.feature.parent.data

import android.content.Context
import com.eelam.tototwende.core.network.ApiClient
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.Child
import com.eelam.tototwende.core.network.ChildList
import com.eelam.tototwende.feature.parent.session.ParentSession
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** The children list with the time it was fetched. */
data class ChildrenSnapshot(val children: List<Child>, val fetchedAt: Long)

/**
 * `GET /parent/children`, cached so Home shows the last known status at once and offline
 * (notes 07 §3.3). The cache holds first names and states only; it is erased on sign-out.
 */
@Singleton
class ChildrenRepository @Inject constructor(
    @param:ApplicationContext context: Context,
    private val session: ParentSession,
) {
    private val prefs = context.getSharedPreferences(ParentSession.CACHE_PREFS, Context.MODE_PRIVATE)

    private val _snapshot = MutableStateFlow(read())
    val snapshot: StateFlow<ChildrenSnapshot?> = _snapshot.asStateFlow()

    suspend fun refresh(): ApiResult<List<Child>> {
        val result = session.call { children() }
        if (result is ApiResult.Ok) {
            val now = System.currentTimeMillis()
            prefs.edit()
                .putString(KEY_LIST, ApiClient.json.encodeToString(ChildList.serializer(), result.body))
                .putLong(KEY_AT, now)
                .apply()
            _snapshot.value = ChildrenSnapshot(result.body.data, now)
        }
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(result.status, result.body.data)
            is ApiResult.Failed -> result
            is ApiResult.Offline -> result
        }
    }

    fun clear() {
        _snapshot.value = null
    }

    private fun read(): ChildrenSnapshot? {
        val raw = prefs.getString(KEY_LIST, null) ?: return null
        val list = runCatching { ApiClient.json.decodeFromString(ChildList.serializer(), raw) }.getOrNull() ?: return null
        return ChildrenSnapshot(list.data, prefs.getLong(KEY_AT, 0))
    }

    private companion object {
        const val KEY_LIST = "children"
        const val KEY_AT = "children_at"
    }
}
