package org.ooni.probe.ui.result

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import ooniprobe.composeapp.generated.resources.Common_Collapse
import ooniprobe.composeapp.generated.resources.Common_Expand
import ooniprobe.composeapp.generated.resources.Measurements_Anomaly
import ooniprobe.composeapp.generated.resources.Measurements_Failed
import ooniprobe.composeapp.generated.resources.Measurements_Ok
import ooniprobe.composeapp.generated.resources.Measurements_Verification_Failed
import ooniprobe.composeapp.generated.resources.Measurements_Verification_Unverified
import ooniprobe.composeapp.generated.resources.Measurements_Verification_Verified
import ooniprobe.composeapp.generated.resources.Modal_UploadFailed_Title
import ooniprobe.composeapp.generated.resources.Res
import ooniprobe.composeapp.generated.resources.Snackbar_ResultsNotUploaded_Text
import ooniprobe.composeapp.generated.resources.ic_cloud_off
import ooniprobe.composeapp.generated.resources.ic_keyboard_arrow_down
import ooniprobe.composeapp.generated.resources.ic_keyboard_arrow_up
import ooniprobe.composeapp.generated.resources.ic_measurement_anomaly
import ooniprobe.composeapp.generated.resources.ic_measurement_failed
import ooniprobe.composeapp.generated.resources.ic_measurement_ok
import ooniprobe.composeapp.generated.resources.ic_shield
import ooniprobe.composeapp.generated.resources.ic_shield_check
import ooniprobe.composeapp.generated.resources.ic_shield_warning
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.ooni.engine.models.TestType
import org.ooni.engine.models.WebConnectivityCategory
import org.ooni.passport.models.VerificationStatus
import org.ooni.probe.data.models.MeasurementModel
import org.ooni.probe.data.models.MeasurementWithUrl
import org.ooni.probe.data.models.ResultModel
import org.ooni.probe.data.models.UrlModel
import org.ooni.probe.ui.result.ResultViewModel.MeasurementGroupItem.Group
import org.ooni.probe.ui.shared.DISABLED_ALPHA
import org.ooni.probe.ui.shared.applyIf
import org.ooni.probe.ui.theme.AppTheme
import org.ooni.probe.ui.theme.LocalCustomColors

val STATUS_ICON_SIZE = 20.dp

@Composable
fun ResultMeasurementCell(
    item: MeasurementWithUrl,
    isResultDone: Boolean,
    onClick: (MeasurementWithUrl) -> Unit,
) {
    val measurement = item.measurement
    val test = measurement.test
    val showMissingUpload = isResultDone && measurement.isDoneAndMissingUpload
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .applyIf(measurement.isDone) {
                clickable { onClick(item) }
            }.alpha(if (measurement.isDone) 1f else DISABLED_ALPHA)
            .padding(16.dp),
    ) {
        TestName(test, item, modifier = Modifier.weight(1f))
        if (showMissingUpload) {
            MissingUploadIcon(
                measurement = measurement,
                modifier = Modifier,
            )
        }
        if (measurement.isDone || isResultDone) {
            if (showMissingUpload) {
                Spacer(Modifier.width(8.dp))
            }
            MeasurementStatusIcon(
                measurement = measurement,
                isResultDone = isResultDone,
            )
            VerificationStatusIcon(
                measurement = measurement,
                modifier = Modifier.padding(start = 4.dp),
            )
        } else if (!isResultDone) {
            CircularProgressIndicator(
                modifier = Modifier.size(STATUS_ICON_SIZE),
            )
        }
    }
}

@Composable
private fun MissingUploadIcon(
    measurement: MeasurementModel,
    modifier: Modifier = Modifier,
) {
    Icon(
        painterResource(Res.drawable.ic_cloud_off),
        contentDescription = stringResource(
            when {
                measurement.isUploadFailed -> Res.string.Modal_UploadFailed_Title
                else -> Res.string.Snackbar_ResultsNotUploaded_Text
            },
        ),
        tint = when {
            measurement.isUploadFailed -> MaterialTheme.colorScheme.error
            else -> LocalContentColor.current
        },
        modifier = modifier.size(STATUS_ICON_SIZE),
    )
}

@Composable
private fun MeasurementStatusIcon(
    measurement: MeasurementModel,
    isResultDone: Boolean,
    modifier: Modifier = Modifier,
) {
    val isFailed = measurement.isFailed || (isResultDone && !measurement.isDone)
    Icon(
        painterResource(
            when {
                isFailed -> Res.drawable.ic_measurement_failed
                measurement.isAnomaly -> Res.drawable.ic_measurement_anomaly
                else -> Res.drawable.ic_measurement_ok
            },
        ),
        contentDescription = stringResource(
            when {
                isFailed -> Res.string.Measurements_Failed
                measurement.isAnomaly -> Res.string.Measurements_Anomaly
                else -> Res.string.Measurements_Ok
            },
        ),
        tint = Color.Unspecified,
        modifier = modifier.size(STATUS_ICON_SIZE),
    )
}

@Composable
private fun VerificationStatusIcon(
    measurement: MeasurementModel,
    modifier: Modifier = Modifier,
) {
    val verificationStatus = measurement.verificationStatus
    if (verificationStatus != null && verificationStatus != VerificationStatus.Unknown) {
        Icon(
            painterResource(
                when (verificationStatus) {
                    VerificationStatus.Verified -> Res.drawable.ic_shield_check
                    VerificationStatus.Failed -> Res.drawable.ic_shield_warning
                    else -> Res.drawable.ic_shield
                },
            ),
            contentDescription = stringResource(
                when (verificationStatus) {
                    VerificationStatus.Verified -> Res.string.Measurements_Verification_Verified
                    VerificationStatus.Failed -> Res.string.Measurements_Verification_Failed
                    else -> Res.string.Measurements_Verification_Unverified
                },
            ),
            tint = when (verificationStatus) {
                VerificationStatus.Verified -> LocalCustomColors.current.success
                VerificationStatus.Failed -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = modifier.size(STATUS_ICON_SIZE),
        )
    }
}

@Composable
private fun TestName(
    test: TestType,
    item: MeasurementWithUrl,
    modifier: Modifier = Modifier,
) {
    val iconResource = when {
        test == TestType.WebConnectivity && item.url != null -> item.url.category.icon
        else -> test.iconRes
    }

    val contentDescription = item.url
        ?.category
        ?.title
        ?.let { stringResource(it) } ?: ""
    iconResource?.let { resource ->
        Icon(
            painterResource(resource),
            contentDescription = contentDescription,
            modifier = Modifier.padding(end = 16.dp).size(24.dp),
        )
    }
    Text(
        text = when (test) {
            TestType.WebConnectivity if item.url != null -> item.url.url
            is TestType.Experimental -> test.name
            else -> stringResource(test.labelRes)
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(end = 8.dp),
    )
}

@Composable
fun ResultGroupMeasurementCell(
    item: Group,
    isResultDone: Boolean,
    onClick: (MeasurementWithUrl) -> Unit,
    onDropdownToggled: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onDropdownToggled() }
            .padding(vertical = 4.dp),
    ) {
        Spacer(Modifier.width(16.dp))
        TestName(item.test, item.measurements.first(), modifier = Modifier.weight(1f))
        IconButton(onClick = { onDropdownToggled() }) {
            Icon(
                painterResource(
                    when {
                        item.isExpanded -> Res.drawable.ic_keyboard_arrow_up
                        else -> Res.drawable.ic_keyboard_arrow_down
                    },
                ),
                contentDescription = stringResource(
                    when {
                        item.isExpanded -> Res.string.Common_Collapse
                        else -> Res.string.Common_Expand
                    },
                ),
            )
        }
    }

    if (!item.isExpanded) return

    Column(modifier = Modifier.padding(start = 32.dp)) {
        item.measurements.forEach { measurement ->
            ResultMeasurementCell(measurement, isResultDone, onClick)
        }
    }
}

@PreviewLightDark
@Composable
fun ResultMeasurementCellPreview() {
    AppTheme {
        Column {
            ResultMeasurementCell(
                item = previewMeasurementItem(
                    test = TestType.WebConnectivity,
                    url = previewUrl("https://www.example.org", WebConnectivityCategory.NEWS),
                    isDone = true,
                    isUploaded = true,
                    verificationStatus = VerificationStatus.Verified,
                ),
                isResultDone = true,
                onClick = {},
            )
            ResultMeasurementCell(
                item = previewMeasurementItem(
                    test = TestType.WebConnectivity,
                    url = previewUrl(
                        "https://www.a-very-long-domain-name-that-should-be-truncated.org/some/path",
                        WebConnectivityCategory.HUMR,
                    ),
                    isDone = true,
                    isAnomaly = true,
                    isUploaded = true,
                    verificationStatus = VerificationStatus.Failed,
                ),
                isResultDone = true,
                onClick = {},
            )
            ResultMeasurementCell(
                item = previewMeasurementItem(
                    test = TestType.Signal,
                    isDone = true,
                    isUploaded = false,
                    verificationStatus = VerificationStatus.Unverified,
                ),
                isResultDone = true,
                onClick = {},
            )
            ResultMeasurementCell(
                item = previewMeasurementItem(
                    test = TestType.Tor,
                    isDone = true,
                    isFailed = true,
                    isUploadFailed = true,
                ),
                isResultDone = true,
                onClick = {},
            )
            ResultMeasurementCell(
                item = previewMeasurementItem(
                    test = TestType.Experimental("echcheck"),
                    isDone = false,
                ),
                isResultDone = true,
                onClick = {},
            )
        }
    }
}

@PreviewLightDark
@Composable
fun ResultMeasurementCellRunningPreview() {
    AppTheme {
        Column {
            ResultMeasurementCell(
                item = previewMeasurementItem(
                    test = TestType.Whatsapp,
                    isDone = true,
                    isUploaded = true,
                ),
                isResultDone = false,
                onClick = {},
            )
            ResultMeasurementCell(
                item = previewMeasurementItem(
                    test = TestType.Telegram,
                    isDone = false,
                ),
                isResultDone = false,
                onClick = {},
            )
        }
    }
}

@PreviewLightDark
@Composable
fun ResultGroupMeasurementCellPreview() {
    AppTheme {
        Column {
            ResultGroupMeasurementCell(
                item = previewGroup(isExpanded = false),
                isResultDone = true,
                onClick = {},
                onDropdownToggled = {},
            )
            ResultGroupMeasurementCell(
                item = previewGroup(isExpanded = true, isRunning = true),
                isResultDone = true,
                onClick = {},
                onDropdownToggled = {},
            )
        }
    }
}

private fun previewGroup(
    isExpanded: Boolean,
    isRunning: Boolean = false,
): Group {
    val test = TestType.Experimental("openvpn")
    return Group(
        test = test,
        measurements = listOf(
            previewMeasurementItem(
                test = test,
                isDone = true,
                isFailed = true,
                isUploaded = true,
            ),
            previewMeasurementItem(
                test = test,
                isDone = true,
                isAnomaly = true,
                isUploaded = true,
                verificationStatus = VerificationStatus.Verified,
            ),
            previewMeasurementItem(
                test = test,
                isDone = !isRunning,
                isUploaded = false,
            ),
        ),
        isExpanded = isExpanded,
    )
}

private fun previewUrl(
    url: String,
    category: WebConnectivityCategory,
) = UrlModel(
    id = UrlModel.Id(1),
    url = url,
    category = category,
    countryCode = null,
)

private fun previewMeasurementItem(
    test: TestType,
    url: UrlModel? = null,
    isDone: Boolean,
    isUploaded: Boolean = false,
    isFailed: Boolean = false,
    isUploadFailed: Boolean = false,
    isAnomaly: Boolean = false,
    verificationStatus: VerificationStatus? = null,
) = MeasurementWithUrl(
    measurement = MeasurementModel(
        id = MeasurementModel.Id(1),
        test = test,
        isDone = isDone,
        isUploaded = isUploaded,
        isFailed = isFailed,
        isUploadFailed = isUploadFailed,
        isAnomaly = isAnomaly,
        reportId = null,
        verificationStatus = verificationStatus,
        urlId = url?.id,
        resultId = ResultModel.Id(1),
    ),
    url = url,
)
