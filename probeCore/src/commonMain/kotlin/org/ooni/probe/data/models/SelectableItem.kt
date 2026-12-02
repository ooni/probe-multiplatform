package org.ooni.probe.data.models

data class SelectableItem<I>(
    val item: I,
    val isSelected: Boolean,
)
