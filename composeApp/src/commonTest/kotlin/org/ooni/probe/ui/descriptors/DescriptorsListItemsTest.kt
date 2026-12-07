package org.ooni.probe.ui.descriptors

import org.ooni.probe.data.models.Descriptor
import org.ooni.probe.data.models.DescriptorType
import org.ooni.probe.ui.descriptors.DescriptorsViewModel.ListItem
import org.ooni.testing.factories.DescriptorFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class DescriptorsListItemsTest {
    private val installed = DescriptorFactory.buildDescriptorWithInstalled(
        name = "Custom",
        shortDescription = "My own test",
    )
    private val installed2 = DescriptorFactory.buildDescriptorWithInstalled(name = "Other")
    private val default = DescriptorFactory
        .buildDescriptorWithInstalled(name = "Websites")
        .let { it.copy(descriptor = it.descriptor.copy(id = Descriptor.Id("00104"))) }

    @Test
    fun showsTitlesWhenMultipleSections() {
        val items = DescriptorsViewModel.buildListItems(
            descriptors = listOf(default, installed),
            collapsedSections = emptySet(),
            filterText = null,
        )

        assertEquals(
            listOf(
                ListItem.SectionTitle(DescriptorType.Installed, isCollapsed = false),
                ListItem.Descriptor(installed, isFirst = true, isLast = true),
                ListItem.SectionTitle(DescriptorType.Default, isCollapsed = false),
                ListItem.Descriptor(default, isFirst = true, isLast = true),
            ),
            items,
        )
    }

    @Test
    fun hidesTitlesWithSingleSection() {
        val items = DescriptorsViewModel.buildListItems(
            descriptors = listOf(default),
            collapsedSections = setOf(DescriptorType.Default),
            filterText = null,
        )

        assertEquals(listOf(ListItem.Descriptor(default, isFirst = true, isLast = true)), items)
    }

    @Test
    fun collapsedSectionHidesItsDescriptors() {
        val items = DescriptorsViewModel.buildListItems(
            descriptors = listOf(default, installed),
            collapsedSections = setOf(DescriptorType.Installed),
            filterText = null,
        )

        assertEquals(
            listOf(
                ListItem.SectionTitle(DescriptorType.Installed, isCollapsed = true),
                ListItem.SectionTitle(DescriptorType.Default, isCollapsed = false),
                ListItem.Descriptor(default, isFirst = true, isLast = true),
            ),
            items,
        )
    }

    @Test
    fun filteringHidesTitlesIgnoresCollapseAndMatchesText() {
        val items = DescriptorsViewModel.buildListItems(
            descriptors = listOf(default, installed),
            collapsedSections = setOf(DescriptorType.Installed),
            filterText = " own ",
        )

        assertEquals(listOf(ListItem.Descriptor(installed, isFirst = true, isLast = true)), items)
    }

    @Test
    fun emptyFilterShowsAllWithoutTitles() {
        val items = DescriptorsViewModel.buildListItems(
            descriptors = listOf(default, installed),
            collapsedSections = emptySet(),
            filterText = "",
        )

        assertEquals(
            listOf(
                ListItem.Descriptor(installed, isFirst = true, isLast = false),
                ListItem.Descriptor(default, isFirst = false, isLast = true),
            ),
            items,
        )
    }

    @Test
    fun firstAndLastArePerSection() {
        val items = DescriptorsViewModel.buildListItems(
            descriptors = listOf(installed, default, installed2),
            collapsedSections = emptySet(),
            filterText = null,
        )

        assertEquals(
            listOf(
                ListItem.SectionTitle(DescriptorType.Installed, isCollapsed = false),
                ListItem.Descriptor(installed, isFirst = true, isLast = false),
                ListItem.Descriptor(installed2, isFirst = false, isLast = true),
                ListItem.SectionTitle(DescriptorType.Default, isCollapsed = false),
                ListItem.Descriptor(default, isFirst = true, isLast = true),
            ),
            items,
        )
    }

    @Test
    fun firstAndLastFollowFilteredResults() {
        val items = DescriptorsViewModel.buildListItems(
            descriptors = listOf(installed, default, installed2),
            collapsedSections = emptySet(),
            filterText = "o",
        )

        assertEquals(
            listOf(
                ListItem.Descriptor(installed, isFirst = true, isLast = false),
                ListItem.Descriptor(installed2, isFirst = false, isLast = true),
            ),
            items,
        )
    }
}
