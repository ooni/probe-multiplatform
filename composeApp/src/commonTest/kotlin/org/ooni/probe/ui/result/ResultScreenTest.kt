package org.ooni.probe.ui.result

import org.ooni.probe.data.models.title

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.test.runTest
import ooniprobe.composeapp.generated.resources.Modal_ReRun_Title
import ooniprobe.composeapp.generated.resources.Modal_ReRun_Websites_Run
import ooniprobe.composeapp.generated.resources.Res
import ooniprobe.composeapp.generated.resources.Snackbar_ResultsSomeNotUploaded_Text
import org.jetbrains.compose.resources.getString
import org.ooni.engine.models.TestType
import org.ooni.engine.models.labelRes
import org.ooni.probe.data.models.MeasurementModel
import org.ooni.probe.data.models.NetTest
import org.ooni.probe.data.models.ResultItem
import org.ooni.testing.factories.DescriptorFactory
import org.ooni.testing.factories.MeasurementModelFactory
import org.ooni.testing.factories.ResultModelFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class ResultScreenTest {
    @Test
    fun showResult() =
        runComposeUiTest {
            val item = ResultItem(
                result = ResultModelFactory.build(),
                network = null,
                descriptor = DescriptorFactory.buildDescriptorWithInstalled(),
                measurements = emptyList(),
                testKeys = emptyList(),
            )
            var title: String? = null
            setContent {
                ResultScreen(
                    state = ResultViewModel.State(
                        result = item,
                        groupedMeasurements = emptyList(),
                    ),
                    onEvent = {},
                )

                title = item.descriptor.title()
            }

            onNodeWithText(title!!).assertExists()
        }

    @Test
    fun rerun() =
        runComposeUiTest {
            val events = mutableListOf<ResultViewModel.Event>()
            val item = ResultItem(
                result = ResultModelFactory.build(isDone = true),
                network = null,
                descriptor = DescriptorFactory.buildDescriptorWithInstalled(
                    name = "websites",
                    netTests = listOf(NetTest(TestType.WebConnectivity)),
                ),
                measurements = listOf(
                    MeasurementModelFactory.buildWithUrl(
                        measurement = MeasurementModelFactory.build(
                            id = MeasurementModel.Id(1),
                        ),
                    ),
                ),
                testKeys = emptyList(),
            )
            setContent {
                ResultScreen(
                    state = ResultViewModel.State(
                        result = item,
                        groupedMeasurements = emptyList(),
                        rerunEnabled = true,
                    ),
                    onEvent = events::add,
                )
            }

            runTest {
                onNodeWithContentDescription(getString(Res.string.Modal_ReRun_Title)).performClick()
                onNodeWithText(getString(Res.string.Modal_ReRun_Websites_Run)).performClick()
                assertEquals(1, events.size)
                assertEquals(ResultViewModel.Event.RerunClicked, events.first())
            }
        }

    @Test
    fun pressBack() =
        runComposeUiTest {
            val events = mutableListOf<ResultViewModel.Event>()
            val item = ResultItem(
                result = ResultModelFactory.build(),
                network = null,
                descriptor = DescriptorFactory.buildDescriptorWithInstalled(),
                measurements = emptyList(),
                testKeys = emptyList(),
            )
            setContent {
                ResultScreen(
                    state = ResultViewModel.State(
                        result = item,
                        groupedMeasurements = emptyList(),
                    ),
                    onEvent = events::add,
                )
            }

            onNodeWithContentDescription("Back").performClick()
            assertEquals(1, events.size)
            assertEquals(ResultViewModel.Event.BackClicked, events.first())
        }

    @Test
    fun uploadOptionIsHiddenWhileTestsAreRunning() =
        runComposeUiTest {
            setContent {
                ResultScreen(
                    state = ResultViewModel.State(
                        result = buildResultItem(),
                        groupedMeasurements = emptyList(),
                        isTesting = true,
                    ),
                    onEvent = {},
                )
            }

            onNodeWithText(getString(Res.string.Snackbar_ResultsSomeNotUploaded_Text))
                .assertDoesNotExist()
        }

    @Test
    fun uploadOptionIsShownForCompletedResultWithMissingUpload() =
        runComposeUiTest {
            setContent {
                ResultScreen(
                    state = ResultViewModel.State(
                        result = buildResultItem(),
                        groupedMeasurements = emptyList(),
                    ),
                    onEvent = {},
                )
            }

            onNodeWithText(getString(Res.string.Snackbar_ResultsSomeNotUploaded_Text))
                .assertExists()
        }

    @Test
    fun clickMeasurementNotUploaded() =
        runComposeUiTest {
            val events = mutableListOf<ResultViewModel.Event>()
            val measurementWithUrl = MeasurementModelFactory.buildWithUrl(
                measurement = MeasurementModelFactory.build(
                    id = MeasurementModel.Id(1),
                    isDone = true,
                    isUploaded = false,
                ),
            )
            val item = ResultItem(
                result = ResultModelFactory.build(isDone = true),
                network = null,
                descriptor = DescriptorFactory.buildDescriptorWithInstalled(),
                measurements = listOf(measurementWithUrl),
                testKeys = emptyList(),
            )
            setContent {
                ResultScreen(
                    state = ResultViewModel.State(
                        result = item,
                        groupedMeasurements = listOf(
                            ResultViewModel.MeasurementGroupItem.Single(measurementWithUrl),
                        ),
                    ),
                    onEvent = events::add,
                )
            }

            onNodeWithText(measurementWithUrl.url?.url ?: getString(measurementWithUrl.measurement.test.labelRes)).performClick()
            assertEquals(1, events.size)
            assertEquals(ResultViewModel.Event.MeasurementClicked(measurementWithUrl), events.first())
        }

    private fun buildResultItem() =
        ResultItem(
            result = ResultModelFactory.build(isDone = true),
            network = null,
            descriptor = DescriptorFactory.buildDescriptorWithInstalled(),
            measurements = listOf(
                MeasurementModelFactory.buildWithUrl(
                    measurement = MeasurementModelFactory.build(isDone = true),
                ),
            ),
            testKeys = emptyList(),
        )
}
