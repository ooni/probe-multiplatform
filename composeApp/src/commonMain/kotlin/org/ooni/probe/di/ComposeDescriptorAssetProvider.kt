package org.ooni.probe.di

import ooniprobe.composeapp.generated.resources.Res
import org.ooni.probe.core.DescriptorAssetProvider
import org.ooni.probe.core.DescriptorAssetSet

/** Reads the active organization's bundled descriptors from Compose resources. */
object ComposeDescriptorAssetProvider : DescriptorAssetProvider {
    override suspend fun load(assetSet: DescriptorAssetSet): String {
        check(assetSet == DescriptorAssetSet.Ooni) { "Compose resources select the active organization asset" }
        return Res.readBytes("files/assets/descriptors.json").decodeToString()
    }
}
