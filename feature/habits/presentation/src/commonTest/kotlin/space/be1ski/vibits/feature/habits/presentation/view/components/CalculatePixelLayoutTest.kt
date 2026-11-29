package space.be1ski.vibits.feature.habits.presentation.view.components

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalculatePixelLayoutTest {
  private val minCell = 7.dp
  private val spacing = 1.dp

  @Test
  fun `when 53 columns at 611 dp and density 1 then columns are 10 px`() {
    val density = Density(1f)

    val layout = calculatePixelLayout(611.dp, 53, minCell, spacing, density)

    assertFalse(layout.useScroll)
    assertEquals(10, layout.columnSize.px(density))
    assertEquals(1, layout.spacing.px(density))
    assertEquals(582, layout.contentWidth.px(density))
    assertTrue(layout.contentWidth.px(density) <= 611)
  }

  @Test
  fun `when density 2 then column is a whole pixel count`() {
    val density = Density(2f)

    val layout = calculatePixelLayout(611.dp, 53, minCell, spacing, density)

    assertFalse(layout.useScroll)
    assertEquals(21, layout.columnSize.px(density))
    assertEquals(10.5.dp, layout.columnSize)
    assertEquals(2, layout.spacing.px(density))
    assertEquals(1217, layout.contentWidth.px(density))
    assertTrue(layout.contentWidth.px(density) <= 1222)
  }

  @Test
  fun `when density 1_5 then the gap is rounded like spacedBy`() {
    val density = Density(1.5f)

    val layout = calculatePixelLayout(611.dp, 53, minCell, spacing, density)

    assertFalse(layout.useScroll)
    assertEquals(2, layout.spacing.px(density))
    assertEquals(15, layout.columnSize.px(density))
    assertEquals(899, layout.contentWidth.px(density))
    assertTrue(layout.contentWidth.px(density) <= 916)
  }

  @Test
  fun `when 54 columns then still fits`() {
    val density = Density(1f)

    val layout = calculatePixelLayout(611.dp, 54, minCell, spacing, density)

    assertFalse(layout.useScroll)
    assertEquals(10, layout.columnSize.px(density))
    assertEquals(593, layout.contentWidth.px(density))
  }

  @Test
  fun `when the width is exactly the minimum then no scroll`() {
    val density = Density(1f)

    val layout = calculatePixelLayout(423.dp, 53, minCell, spacing, density)

    assertFalse(layout.useScroll)
    assertEquals(7, layout.columnSize.px(density))
  }

  @Test
  fun `when one pixel narrower then scrolls with the minimum size`() {
    val density = Density(1f)

    val layout = calculatePixelLayout(422.dp, 53, minCell, spacing, density)

    assertTrue(layout.useScroll)
    assertEquals(7, layout.columnSize.px(density))
    assertEquals(423, layout.contentWidth.px(density))
  }

  private fun Dp.px(density: Density): Int = with(density) { roundToPx() }
}
