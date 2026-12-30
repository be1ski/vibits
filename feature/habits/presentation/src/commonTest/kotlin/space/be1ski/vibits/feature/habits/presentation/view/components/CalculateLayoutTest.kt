package space.be1ski.vibits.feature.habits.presentation.view.components

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalculateLayoutTest {
  private val minCell = 7.dp
  private val spacing = 1.dp

  @Test
  fun `when 53 columns at 611 dp and density 1 then columns are 10 px`() {
    val density = Density(1f)

    val layout = density.calculateLayout(611, 53, minCell, spacing, labelWidth = 0.dp)

    assertFalse(layout.useScroll)
    assertEquals(10, layout.columnSize.px(density))
    assertEquals(1, layout.spacing.px(density))
    assertEquals(582, layout.contentWidth.px(density))
  }

  @Test
  fun `when density 2 then column is a whole pixel count`() {
    val density = Density(2f)

    val layout = density.calculateLayout(1222, 53, minCell, spacing, labelWidth = 0.dp)

    assertFalse(layout.useScroll)
    assertEquals(21, layout.columnSize.px(density))
    assertEquals(10.5.dp, layout.columnSize)
    assertEquals(2, layout.spacing.px(density))
    assertEquals(1217, layout.contentWidth.px(density))
  }

  @Test
  fun `when density 1_5 then the gap is rounded like spacedBy`() {
    val density = Density(1.5f)

    val layout = density.calculateLayout(916, 53, minCell, spacing, labelWidth = 0.dp)

    assertFalse(layout.useScroll)
    assertEquals(2, layout.spacing.px(density))
    assertEquals(15, layout.columnSize.px(density))
    assertEquals(899, layout.contentWidth.px(density))
  }

  @Test
  fun `when 54 columns then still fits`() {
    val density = Density(1f)

    val layout = density.calculateLayout(611, 54, minCell, spacing, labelWidth = 0.dp)

    assertFalse(layout.useScroll)
    assertEquals(10, layout.columnSize.px(density))
    assertEquals(593, layout.contentWidth.px(density))
  }

  @Test
  fun `when the width is exactly the minimum then no scroll`() {
    val density = Density(1f)

    val layout = density.calculateLayout(423, 53, minCell, spacing, labelWidth = 0.dp)

    assertFalse(layout.useScroll)
    assertEquals(7, layout.columnSize.px(density))
  }

  @Test
  fun `when one pixel narrower then scrolls with the minimum size`() {
    val density = Density(1f)

    val layout = density.calculateLayout(422, 53, minCell, spacing, labelWidth = 0.dp)

    assertTrue(layout.useScroll)
    assertEquals(7, layout.columnSize.px(density))
    assertEquals(423, layout.contentWidth.px(density))
  }

  @Test
  fun `when 53 columns at 328 dp and density 3 then the year fits with 5 dp cells`() {
    val density = Density(3f)

    val layout = density.calculateLayout(984, 53, 4.dp, spacing, labelWidth = 0.dp)

    assertFalse(layout.useScroll)
    assertEquals(15, layout.columnSize.px(density))
    assertEquals(951, layout.contentWidth.px(density))
  }

  @Test
  fun `when a phone is 320 dp wide then 53 and 54 columns fit at any density`() {
    for (scale in listOf(0.75f, 0.875f, 1f, 1.5f, 1.625f, 2f, 2.625f, 2.75f, 2.8125f, 3f, 3.5f, 4f)) {
      for (columns in listOf(53, 54)) {
        val layout = Density(scale).calculateLayout((288 * scale).toInt(), columns, 4.dp, spacing, labelWidth = 0.dp)

        assertFalse(layout.useScroll, "$columns columns at density $scale")
      }
    }
  }

  @Test
  fun `when the minimum is zero then the columns shrink instead of scrolling`() {
    val density = Density(1f)

    val layout = density.calculateLayout(248, 7, 0.dp, 2.dp, labelWidth = 200.dp)

    assertFalse(layout.useScroll)
    assertEquals(4, layout.columnSize.px(density))
  }

  @Test
  fun `when the legend and its gap both round up then the columns give way`() {
    val density = Density(0.75f)

    // A legend of 19.5 -> 20 px, a gap of 1.5 -> 2 px, 7 columns of 10 px and 6 gaps of 2 px.
    assertEquals(10, density.calculateLayout(104, 7, 10.dp, 2.dp, 26.dp).columnSize.px(density))
    assertEquals(9, density.calculateLayout(103, 7, 10.dp, 2.dp, 26.dp).columnSize.px(density))
  }

  @Test
  fun `when any density and width then the label and the columns fill the width or the grid scrolls`() {
    for (scale in listOf(0.75f, 0.875f, 1f, 1.5f, 1.625f, 2f, 2.625f, 3f, 3.5f)) {
      for (columns in listOf(7, 53, 54)) {
        for (gap in listOf(1.dp, 2.dp)) {
          for (label in listOf(0.dp, 26.dp, 200.dp)) {
            assertFillsWidth(Density(scale), columns, gap, label)
          }
        }
      }
    }
  }

  private fun assertFillsWidth(
    density: Density,
    columns: Int,
    gap: Dp,
    label: Dp,
  ) {
    val labelPx = if (label > 0.dp) label.px(density) + gap.px(density) else 0
    val gapsPx = gap.px(density) * (columns - 1)
    val minPx = (4 * density.density).toInt()
    for (widthPx in (300 * density.density).toInt()..(800 * density.density).toInt()) {
      val layout = density.calculateLayout(widthPx, columns, 4.dp, gap, label)
      val case = "$widthPx px, density ${density.density}, $columns columns, gap $gap, label $label"

      assertEquals(labelPx + minPx * columns + gapsPx > widthPx, layout.useScroll, "scroll at $case")
      val freePx = widthPx - labelPx - layout.columnSize.px(density) * columns - layout.spacing.px(density) * (columns - 1)
      assertTrue(layout.useScroll || freePx in 0 until columns, "$freePx px free at $case")
    }
  }

  private fun Dp.px(density: Density): Int = with(density) { roundToPx() }
}
