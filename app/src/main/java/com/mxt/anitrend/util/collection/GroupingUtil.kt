package com.mxt.anitrend.util.collection

import com.mxt.anitrend.model.entity.anilist.edge.CharacterEdge
import com.mxt.anitrend.model.entity.anilist.edge.MediaEdge
import com.mxt.anitrend.model.entity.anilist.edge.StaffEdge
import com.mxt.anitrend.model.entity.base.CharacterStaffBase
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.base.StaffBase
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.model.entity.group.RecyclerHeaderItem
import com.mxt.anitrend.model.entity.group.RecyclerItem
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil
import java.util.*

/**
 * Created by max on 2018/02/18.
 * TextUtil for group various types of media
 */

object GroupingUtil {

    /**
     * Groups media by the media format, assuming that the media has be sorted by format
     * @see KeyUtil.MediaFormat
     * <br></br>
     *
     * Use when the server response is ordered by [KeyUtil.MediaSort.FORMAT].
     *
     *
     * @param edges The potential external model response which needs to be grouped
     * @param model The current model item/s containing all data minus current mediaItems
     */
    fun groupMediaByFormat(edges: List<MediaBase>, model: List<RecyclerItem>?): List<RecyclerItem> {
        val entityMap = model.orEmpty().toMutableList()

        val map = edges.filter {
            !it.format.isNullOrBlank()
        }.groupBy {
            it.format.orEmpty()
        }

        for ((key, value) in CompatUtil.getKeyFilteredMap(map)) {
            val recyclerHeaderItem = RecyclerHeaderItem(key, value.size)
            if (!entityMap.contains(recyclerHeaderItem)) {
                entityMap.add(recyclerHeaderItem)
            }
            entityMap.addAll(value)
        }
        return getDifference(model, entityMap)
    }

    /**
     * Groups media by the media format, assuming that the media has be sorted by language
     * @see KeyUtil.StaffSort
     * <br></br>
     *
     * Use when the server response is ordered by [KeyUtil.StaffSort.LANGUAGE].
     *
     *
     * @param edges The potential external model response which needs to be grouped
     * @param model The current model item/s containing all data minus current mediaItems
     */
    fun groupStaffByLanguage(edges: List<StaffBase>, model: List<RecyclerItem>?): List<RecyclerItem> {
        val entityMap = model.orEmpty().toMutableList()

        val map = edges.filter {
            !it.language.isNullOrBlank()
        }.groupBy {
            it.language.orEmpty()
        }

        for ((key, value) in CompatUtil.getKeyFilteredMap(map)) {
            val recyclerHeaderItem = RecyclerHeaderItem(key, value.size)
            if (!entityMap.contains(recyclerHeaderItem)) {
                entityMap.add(recyclerHeaderItem)
            }
            entityMap.addAll(value)
        }
        return getDifference(model, entityMap)
    }

    /**
     * Groups edge container items their media/node and the character role
     * N.B. In this use case the main model is not used to check for existence
     * of a given role because the voiceActors and characterRoles are grouped by media
     * <br></br>
     *
     * Character actor grouping is consumed by the unified Character destination.
     *
     * @see EdgeContainer
     * <br></br>
     *
     *
     * @param edges The potential external model response which needs to be grouped
     */
    fun groupActorMediaEdge(edges: List<MediaEdge>): List<RecyclerItem> {
        val entityMap = ArrayList<RecyclerItem>()
        for (edge in edges) {
            if (!edge.characterRole.isNullOrBlank()) {
                edge.node.subGroupTitle = edge.characterRole
            }
            entityMap.add(edge.node)
            edge.voiceActors?.let { voiceActors ->
                if (!CompatUtil.isEmpty(voiceActors)) {
                    entityMap.addAll(voiceActors)
                }
            }
        }
        return entityMap
    }

    /**
     * Groups edge container items their media/node and the media relation type
     * @see MediaEdge
     * <br></br>
     *
     *
     * @param edges The potential external model response which needs to be grouped
     */
    fun groupMediaByRelationType(edges: List<MediaEdge>): List<RecyclerItem> {
        val entityMap = ArrayList<RecyclerItem>()
        for (edge in edges.sortedBy { it.relationType.orEmpty() }) {
            val relationType = edge.relationType.orEmpty()
            val recyclerHeaderItem = RecyclerHeaderItem(relationType)
            if (!entityMap.contains(recyclerHeaderItem)) {
                val totalItems = edges.map { it.relationType.orEmpty() }
                    .filter { role ->
                        CompatUtil.equals(
                            role,
                            relationType,
                        )
                    }
                    .count()
                recyclerHeaderItem.size = totalItems
                entityMap.add(recyclerHeaderItem)
            }
            entityMap.add(edge.node)
        }
        return entityMap
    }

    /**
     * Groups characters by role without requiring contiguous input roles.
     * @see KeyUtil.CharacterRole
     * <br></br>
     *
     * @param edges The potential external model response which needs to be grouped
     * @param model The current model item/s containing all data minus current mediaItems
     */
    fun groupCharactersByRole(edges: List<CharacterEdge>, model: List<RecyclerItem>?): List<RecyclerItem> = groupEdgesByRole(
        edges,
        model,
        roleOf = { it.role.orEmpty() },
        nodeOf = { it.node },
    )

    /**
     * Groups characters by year
     * <br></br>
     *
     *
     * @param edges The potential external model response which needs to be grouped
     * @param model The current model item/s containing all data minus current mediaItems
     */
    fun groupCharactersByYear(edges: List<MediaEdge>, model: List<RecyclerItem>?): List<RecyclerItem> {
        val entityMap = model.orEmpty().toMutableList()

        val years = edges.map {
            val year = it.node.startDate?.year ?: 0
            when (year) {
                0 -> "TBA"
                else -> year.toString()
            }
        }.distinct().sorted()

        for (year in years.reversed()) {
            val recyclerHeaderItem = RecyclerHeaderItem(year, 0, false)
            if (!entityMap.contains(recyclerHeaderItem)) {
                entityMap.add(recyclerHeaderItem)
            }

            val characters = edges.filter { mediaEdge ->
                val startYear = mediaEdge.node.startDate?.year ?: 0
                when (startYear) {
                    0 -> "TBA" == year
                    else -> startYear.toString() == year
                }
            }.flatMap { mediaEdge ->
                mediaEdge.characters.orEmpty().map { character ->
                    CharacterStaffBase(character, mediaEdge.node)
                }
            }
            entityMap.addAll(characters)
        }

        return getDifference(model, entityMap)
    }

    /**
     * Groups staff by role without requiring contiguous input roles.
     * <br></br>
     *
     * @param edges The potential external model response which needs to be grouped
     * @param model The current model item/s containing all data minus current mediaItems
     */
    fun groupStaffByRole(edges: List<StaffEdge>, model: List<RecyclerItem>?): List<RecyclerItem> = groupEdgesByRole(
        edges,
        model,
        roleOf = { it.role.orEmpty() },
        nodeOf = { it.node },
        capitalizeRole = false,
    )

    /**
     * Groups media by staff role without requiring contiguous input roles.
     * <br></br>
     *
     * @param edges The potential external model response which needs to be grouped
     * @param model The current model item/s containing all data minus current mediaItems
     */
    fun groupMediaByStaffRole(edges: List<MediaEdge>, model: List<RecyclerItem>?): List<RecyclerItem> = groupEdgesByRole(
        edges,
        model,
        roleOf = { it.staffRole.orEmpty() },
        nodeOf = { it.node },
        capitalizeRole = false,
    )

    /**
     * Keep each role's nodes together before flattening accepted, possibly paged input.
     * Preserve first-seen role order and the original node order within each role.
     * Character roles are enum labels; staff roles retain service-provided casing.
     */
    private inline fun <T> groupEdgesByRole(
        edges: List<T>,
        model: List<RecyclerItem>?,
        roleOf: (T) -> String,
        nodeOf: (T) -> RecyclerItem,
        capitalizeRole: Boolean = true,
    ): List<RecyclerItem> {
        if (edges.isEmpty()) return emptyList()

        val groups = edges.groupBy(roleOf)
        val items = ArrayList<RecyclerItem>((model?.size ?: 0) + edges.size + groups.size)
        if (model != null) items.addAll(model)

        for ((role, group) in groups) {
            val header = RecyclerHeaderItem(role, group.size, capitalizeRole)
            if (model?.contains(header) != true) items.add(header)
            for (edge in group) items.add(nodeOf(edge))
        }
        return if (model == null) items else getDifference(model, items)
    }

    /**
     * Returns only new items that were not previously added to the list
     * <br></br>
     *
     * @param model Existing items thus far from a paginated result set
     * @param recyclerItems Model that holds all grouped items including previously stored results
     */
    private fun getDifference(model: List<RecyclerItem>?, recyclerItems: List<RecyclerItem>): List<RecyclerItem> {
        val currentSize = model?.size ?: 0
        return if (currentSize < recyclerItems.size) recyclerItems.subList(currentSize, recyclerItems.size) else emptyList()
    }
}
