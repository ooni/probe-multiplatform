package org.ooni.probe.ui.models
import org.ooni.probe.data.models.Descriptor
import org.ooni.probe.config.OrganizationConfig

val Descriptor.runLink: String
    get() = "${OrganizationConfig.ooniRunDashboardUrl}/v2/${id.value}"

fun Descriptor.title(): String = nameIntl?.getCurrent() ?: name
