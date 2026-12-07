package org.ooni.probe.ui.descriptors

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import org.ooni.probe.data.models.Descriptor
import org.ooni.probe.data.models.DescriptorItem
import org.ooni.probe.data.models.DescriptorType
import org.ooni.probe.data.models.DescriptorUpdateOperationState
import org.ooni.probe.data.models.DescriptorsUpdateState
import org.ooni.probe.data.models.SettingsKey
import org.ooni.probe.data.models.toDescriptorItem

class DescriptorsViewModel(
    goToDescriptor: (Descriptor.Id) -> Unit,
    goToReviewDescriptorUpdates: (List<Descriptor.Id>?) -> Unit,
    goToAddDescriptorUrl: () -> Unit,
    getTestDescriptors: () -> Flow<List<DescriptorItem>>,
    observeDescriptorUpdateState: () -> Flow<DescriptorsUpdateState>,
    startDescriptorsUpdates: suspend (List<Descriptor>?) -> Unit,
    dismissDescriptorsUpdateNotice: () -> Unit,
    canPullToRefresh: Boolean,
    private val getPreference: (SettingsKey) -> Flow<Any?>,
    private val setPreference: suspend (SettingsKey, Any?) -> Unit,
) : ViewModel() {
    private val events = MutableSharedFlow<Event>(extraBufferCapacity = 1)

    private val _state = MutableStateFlow(State(canPullToRefresh = canPullToRefresh))
    val state = _state.asStateFlow()

    private val filterText = MutableStateFlow<String?>(null)

    init {
        observeDescriptorUpdateState()
            .onEach { updates ->
                _state.update { state ->
                    state.copy(
                        availableUpdates = updates.availableUpdates.map { it.toDescriptorItem() },
                        descriptorsUpdateOperationState = updates.operationState,
                    )
                }
            }.launchIn(viewModelScope)

        combine(
            getTestDescriptors(),
            getPreference(SettingsKey.DESCRIPTOR_SECTIONS_COLLAPSED),
            filterText,
        ) { tests, collapsedSectionsPreference, filterText ->
            val items = buildListItems(
                descriptors = tests,
                collapsedSections = collapsedSectionsPreference.toCollapsedSections(),
                filterText = filterText,
            )
            _state.update { it.copy(items = items, filterText = filterText) }
        }.launchIn(viewModelScope)

        events
            .filterIsInstance<Event.DescriptorClicked>()
            .onEach { event -> goToDescriptor(event.descriptor.descriptor.id) }
            .launchIn(viewModelScope)

        events
            .filterIsInstance<Event.ToggleSection>()
            .onEach { (type) -> toggleSection(type) }
            .launchIn(viewModelScope)

        events
            .filterIsInstance<Event.FetchUpdatedDescriptors>()
            .onEach { startDescriptorsUpdates(null) }
            .launchIn(viewModelScope)

        events
            .filterIsInstance<Event.ReviewUpdatesClicked>()
            .onEach {
                dismissDescriptorsUpdateNotice()
                goToReviewDescriptorUpdates(null)
            }.launchIn(viewModelScope)

        events
            .filterIsInstance<Event.UpdateDescriptorClicked>()
            .onEach {
                dismissDescriptorsUpdateNotice()
                goToReviewDescriptorUpdates(listOf(it.descriptor.descriptor.id))
            }.launchIn(viewModelScope)

        events
            .filterIsInstance<Event.CancelUpdatesClicked>()
            .onEach { dismissDescriptorsUpdateNotice() }
            .launchIn(viewModelScope)

        events
            .filterIsInstance<Event.AddClicked>()
            .onEach { goToAddDescriptorUrl() }
            .launchIn(viewModelScope)

        events
            .filterIsInstance<Event.FilterClicked>()
            .onEach { filterText.value = "" }
            .launchIn(viewModelScope)

        events
            .filterIsInstance<Event.FilterTextChanged>()
            .onEach { event -> filterText.value = event.text }
            .launchIn(viewModelScope)

        events
            .filterIsInstance<Event.CloseFilterClicked>()
            .onEach { filterText.value = null }
            .launchIn(viewModelScope)
    }

    fun onEvent(event: Event) {
        events.tryEmit(event)
    }

    private suspend fun toggleSection(type: DescriptorType) {
        val collapsedSections = getPreference(SettingsKey.DESCRIPTOR_SECTIONS_COLLAPSED)
            .first()
            .toCollapsedSections()
        val newCollapsedSections = when {
            collapsedSections.contains(type) -> collapsedSections - type
            else -> collapsedSections + type
        }
        setPreference(
            SettingsKey.DESCRIPTOR_SECTIONS_COLLAPSED,
            newCollapsedSections.map { it.key }.toSet(),
        )
    }

    private fun Any?.toCollapsedSections() =
        @Suppress("UNCHECKED_CAST")
        (this as? Set<String>)?.mapNotNull { DescriptorType.fromKey(it) }.orEmpty().toSet()

    data class State(
        val items: List<ListItem> = emptyList(),
        val availableUpdates: List<DescriptorItem> = emptyList(),
        val descriptorsUpdateOperationState: DescriptorUpdateOperationState = DescriptorUpdateOperationState.Idle,
        val canPullToRefresh: Boolean = true,
        val filterText: String? = null,
    ) {
        val isRefreshing: Boolean
            get() = descriptorsUpdateOperationState == DescriptorUpdateOperationState.FetchingUpdates

        val isFiltering get() = filterText != null
    }

    sealed interface ListItem {
        val key: String

        data class SectionTitle(
            val type: DescriptorType,
            val isCollapsed: Boolean,
        ) : ListItem {
            override val key get() = "section-${type.key}"
        }

        data class Descriptor(
            val item: DescriptorItem,
            val isFirst: Boolean,
            val isLast: Boolean,
        ) : ListItem {
            override val key get() = "descriptor-${item.descriptor.id.value}"
        }
    }

    sealed interface Event {
        data class DescriptorClicked(
            val descriptor: DescriptorItem,
        ) : Event

        data class ToggleSection(
            val type: DescriptorType,
        ) : Event

        data class UpdateDescriptorClicked(
            val descriptor: DescriptorItem,
        ) : Event

        data object FetchUpdatedDescriptors : Event

        data object ReviewUpdatesClicked : Event

        data object CancelUpdatesClicked : Event

        data object AddClicked : Event

        data object FilterClicked : Event

        data class FilterTextChanged(
            val text: String,
        ) : Event

        data object CloseFilterClicked : Event
    }

    companion object {
        fun buildListItems(
            descriptors: List<DescriptorItem>,
            collapsedSections: Set<DescriptorType>,
            filterText: String?,
        ): List<ListItem> {
            val sections = descriptors
                .filter { it.matches(filterText) }
                .groupBy {
                    when {
                        it.isDefault() -> DescriptorType.Default
                        else -> DescriptorType.Installed
                    }
                }
            val orderedSections = listOf(DescriptorType.Installed, DescriptorType.Default)
                .mapNotNull { type -> sections[type]?.let { type to it } }

            val showTitles = filterText == null && orderedSections.size > 1
            return when {
                showTitles -> {
                    orderedSections.flatMap { (type, sectionDescriptors) ->
                        val isCollapsed = collapsedSections.contains(type)
                        buildList {
                            add(ListItem.SectionTitle(type, isCollapsed))
                            if (!isCollapsed) {
                                addAll(sectionDescriptors.toDescriptorListItems())
                            }
                        }
                    }
                }
                 else -> {
                     // Without titles, all descriptors are shown as a single group
                     orderedSections.flatMap { it.second }.toDescriptorListItems()
                 }
            }
        }

        private fun List<DescriptorItem>.toDescriptorListItems() =
            mapIndexed { index, item ->
                ListItem.Descriptor(
                    item = item,
                    isFirst = index == 0,
                    isLast = index == lastIndex,
                )
            }

        private fun DescriptorItem.matches(filter: String?): Boolean {
            if (filter == null) return true
            val query = filter.trim()
            return title().contains(query, ignoreCase = true) ||
                shortDescription()?.contains(query, ignoreCase = true) == true
        }
    }
}
