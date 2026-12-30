/*
 * Copyright 2020 The Android Open Source Project
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// Taken from org.jetbrains.compose.material:material-icons-core and material-icons-extended 1.7.3, cut down to the
// icons the app uses, with the path builder calls rewritten as SVG path strings.

package space.be1ski.vibits.core.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object Icons {
  val Default = Filled

  object Filled {
    val Add: ImageVector by materialIcon(
      "Filled.Add",
      "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z",
    )

    val AddTask: ImageVector by materialIcon(
      "Filled.AddTask",
      "M22,5.18L10.59,16.6l-4.24,-4.24l1.41,-1.41l2.83,2.83l10,-10L22,5.18zM12,20c-4.41,0 -8,-3.59 -8,-8" +
        "s3.59,-8 8,-8c1.57,0 3.04,0.46 4.28,1.25l1.45,-1.45C16.1,2.67 14.13,2 12,2C6.48,2 2,6.48 2,12" +
        "s4.48,10 10,10c1.73,0 3.36,-0.44 4.78,-1.22l-1.5,-1.5C14.28,19.74 13.17,20 12,20zM19,15h-3v2h3v3h2v-3h3v-2" +
        "h-3v-3h-2V15z",
    )

    val AutoAwesome: ImageVector by materialIcon(
      "Filled.AutoAwesome",
      "M19,9l1.25,-2.75L23,5l-2.75,-1.25L19,1l-1.25,2.75L15,5l2.75,1.25L19,9zM11.5,9.5L9,4L6.5,9.5L1,12l5.5,2.5" +
        "L9,20l2.5,-5.5L17,12l-5.5,-2.5zM19,15l-1.25,2.75L15,19l2.75,1.25L19,23l1.25,-2.75L23,19l-2.75,-1.25L19,15z",
    )

    val Bedtime: ImageVector by materialIcon(
      "Filled.Bedtime",
      "M12.34,2.02C6.59,1.82 2,6.42 2,12c0,5.52 4.48,10 10,10c3.71,0 6.93,-2.02 8.66,-5.02" +
        "C13.15,16.73 8.57,8.55 12.34,2.02z",
    )

    val Check: ImageVector by materialIcon(
      "Filled.Check",
      "M9,16.17L4.83,12l-1.42,1.41L9,19L21,7l-1.41,-1.41z",
    )

    val CheckCircle: ImageVector by materialIcon(
      "Filled.CheckCircle",
      "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10s10,-4.48 10,-10S17.52,2 12,2zM10,17l-5,-5l1.41,-1.41L10,14.17" +
        "l7.59,-7.59L19,8l-9,9z",
    )

    val ChevronLeft: ImageVector by materialIcon(
      "Filled.ChevronLeft",
      "M15.41,7.41L14,6l-6,6l6,6l1.41,-1.41L10.83,12z",
    )

    val ChevronRight: ImageVector by materialIcon(
      "Filled.ChevronRight",
      "M10,6L8.59,7.41L13.17,12l-4.58,4.59L10,18l6,-6z",
    )

    val Delete: ImageVector by materialIcon(
      "Filled.Delete",
      "M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7H6v12zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4z",
    )

    val DeleteForever: ImageVector by materialIcon(
      "Filled.DeleteForever",
      "M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2L18,7L6,7v12zM8.46,11.88l1.41,-1.41L12,12.59l2.12,-2.12l1.41,1.41" +
        "L13.41,14l2.12,2.12l-1.41,1.41L12,15.41l-2.12,2.12l-1.41,-1.41L10.59,14l-2.13,-2.12zM15.5,4l-1,-1h-5l-1,1" +
        "L5,4v2h14L19,4z",
    )

    val Edit: ImageVector by materialIcon(
      "Filled.Edit",
      "M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25zM20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41l-2.34,-2.34" +
        "c-0.39,-0.39 -1.02,-0.39 -1.41,0l-1.83,1.83l3.75,3.75l1.83,-1.83z",
    )

    val FitnessCenter: ImageVector by materialIcon(
      "Filled.FitnessCenter",
      "M20.57,14.86L22,13.43L20.57,12L17,15.57L8.43,7L12,3.43L10.57,2L9.14,3.43L7.71,2L5.57,4.14L4.14,2.71" +
        "L2.71,4.14l1.43,1.43L2,7.71l1.43,1.43L2,10.57L3.43,12L7,8.43L15.57,17L12,20.57L13.43,22l1.43,-1.43" +
        "L16.29,22l2.14,-2.14l1.43,1.43l1.43,-1.43l-1.43,-1.43L22,16.29z",
    )

    val KeyboardArrowDown: ImageVector by materialIcon(
      "Filled.KeyboardArrowDown",
      "M7.41,8.59L12,13.17l4.59,-4.58L18,10l-6,6l-6,-6l1.41,-1.41z",
    )

    val NoFood: ImageVector by materialIcon(
      "Filled.NoFood",
      "M11.35,8.52L11,5h5V1h2v4h5l-1.38,13.79L11.35,8.52zM1,21v1c0,0.55 0.45,1 1,1h13c0.55,0 1,-0.45 1,-1v-1H1z" +
        "M21.9,21.9L2.1,2.1L0.69,3.51l5.7,5.7C3.28,9.87 1,11.99 1,15h11.17l2,2H1v2h15v-0.17l4.49,4.49L21.9,21.9z",
    )

    val Refresh: ImageVector by materialIcon(
      "Filled.Refresh",
      "M17.65,6.35C16.2,4.9 14.21,4 12,4c-4.42,0 -7.99,3.58 -7.99,8s3.57,8 7.99,8c3.73,0 6.84,-2.55 7.73,-6h-2.08" +
        "c-0.82,2.33 -3.04,4 -5.65,4c-3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6c1.66,0 3.14,0.69 4.22,1.78L13,11h7V4" +
        "l-2.35,2.35z",
    )

    val School: ImageVector by materialIcon(
      "Filled.School",
      "M5,13.18v4L12,21l7,-3.82v-4L12,17l-7,-3.82zM12,3L1,9l11,6l9,-4.91V17h2V9L12,3z",
    )

    val SelfImprovement: ImageVector by materialIcon(
      "Filled.SelfImprovement",
      "M12,6m-2,0a2 2 0 1 1 4 0a2 2 0 1 1 -4 0",
      "M21,16v-2c-2.24,0 -4.16,-0.96 -5.6,-2.68l-1.34,-1.6C13.68,9.26 13.12,9 12.53,9h-1.05" +
        "c-0.59,0 -1.15,0.26 -1.53,0.72l-1.34,1.6C7.16,13.04 5.24,14 3,14v2c2.77,0 5.19,-1.17 7,-3.25V15l-3.88,1.55" +
        "C5.45,16.82 5,17.48 5,18.21C5,19.2 5.8,20 6.79,20H9v-0.5c0,-1.38 1.12,-2.5 2.5,-2.5h3" +
        "c0.28,0 0.5,0.22 0.5,0.5S14.78,18 14.5,18h-3c-0.83,0 -1.5,0.67 -1.5,1.5V20h7.21C18.2,20 19,19.2 19,18.21" +
        "c0,-0.73 -0.45,-1.39 -1.12,-1.66L14,15v-2.25C15.81,14.83 18.23,16 21,16z",
    )

    val Settings: ImageVector by materialIcon(
      "Filled.Settings",
      "M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58" +
        "c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96" +
        "c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84" +
        "c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33" +
        "c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58" +
        "C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32" +
        "c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54" +
        "c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54" +
        "c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32" +
        "c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94zM12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6" +
        "s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z",
    )

    val Tune: ImageVector by materialIcon(
      "Filled.Tune",
      "M3,17v2h6v-2L3,17zM3,5v2h10L13,5L3,5zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2L3,11v2h4v2h2L9,9L7,9zM21,13v-2" +
        "L11,11v2h10zM15,9h2L17,7h4L21,5h-4L17,3h-2v6z",
    )

    val WaterDrop: ImageVector by materialIcon(
      "Filled.WaterDrop",
      "M12,2c-5.33,4.55 -8,8.48 -8,11.8c0,4.98 3.8,8.2 8,8.2s8,-3.22 8,-8.2C20,10.48 17.33,6.55 12,2zM7.83,14" +
        "c0.37,0 0.67,0.26 0.74,0.62c0.41,2.22 2.28,2.98 3.64,2.87c0.43,-0.02 0.79,0.32 0.79,0.75" +
        "c0,0.4 -0.32,0.73 -0.72,0.75c-2.13,0.13 -4.62,-1.09 -5.19,-4.12C7.01,14.42 7.37,14 7.83,14z",
    )
  }

  object Outlined {
    val Cloud: ImageVector by materialIcon(
      "Outlined.Cloud",
      "M12,6c2.62,0 4.88,1.86 5.39,4.43l0.3,1.5l1.53,0.11c1.56,0.1 2.78,1.41 2.78,2.96c0,1.65 -1.35,3 -3,3H6" +
        "c-2.21,0 -4,-1.79 -4,-4c0,-2.05 1.53,-3.76 3.56,-3.97l1.07,-0.11l0.5,-0.95C8.08,7.14 9.94,6 12,6m0,-2" +
        "C9.11,4 6.6,5.64 5.35,8.04C2.34,8.36 0,10.91 0,14c0,3.31 2.69,6 6,6h13c2.76,0 5,-2.24 5,-5" +
        "c0,-2.64 -2.05,-4.78 -4.65,-4.96C18.67,6.59 15.64,4 12,4z",
    )

    val Description: ImageVector by materialIcon(
      "Outlined.Description",
      "M8,16h8v2L8,18zM8,12h8v2L8,14zM14,2L6,2c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.89,2 1.99,2L18,22c1.1,0 2,-0.9 2,-2" +
        "L20,8l-6,-6zM18,20L6,20L6,4h7v5h5v11z",
    )

    val PhoneAndroid: ImageVector by materialIcon(
      "Outlined.PhoneAndroid",
      "M16,1L8,1C6.34,1 5,2.34 5,4v16c0,1.66 1.34,3 3,3h8c1.66,0 3,-1.34 3,-3L19,4c0,-1.66 -1.34,-3 -3,-3zM17,18" +
        "L7,18L7,4h10v14zM14,21h-4v-1h4v1z",
    )

    val PlayCircle: ImageVector by materialIcon(
      "Outlined.PlayCircle",
      "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10s10,-4.48 10,-10S17.52,2 12,2zM12,20c-4.41,0 -8,-3.59 -8,-8" +
        "s3.59,-8 8,-8s8,3.59 8,8S16.41,20 12,20zM9.5,16.5l7,-4.5l-7,-4.5V16.5z",
    )
  }

  object AutoMirrored {
    object Filled {
      val ArrowBack: ImageVector by materialIcon(
        "AutoMirrored.Filled.ArrowBack",
        "M20,11H7.83l5.59,-5.59L12,4l-8,8l8,8l1.41,-1.41L7.83,13H20v-2z",
        autoMirror = true,
      )

      val DirectionsWalk: ImageVector by materialIcon(
        "AutoMirrored.Filled.DirectionsWalk",
        "M13.5,5.5c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2s-2,0.9 -2,2s0.9,2 2,2zM9.8,8.9L7,23h2.1l1.8,-8l2.1,2v6h2v-7.5" +
          "l-2.1,-2l0.6,-3C14.8,12 16.8,13 19,13v-2c-1.9,0 -3.5,-1 -4.3,-2.4l-1,-1.6c-0.4,-0.6 -1,-1 -1.7,-1" +
          "c-0.3,0 -0.5,0.1 -0.8,0.1L6,8.3V13h2V9.6l1.8,-0.7",
        autoMirror = true,
      )

      val List: ImageVector by materialIcon(
        "AutoMirrored.Filled.List",
        "M3,13h2v-2L3,11v2zM3,17h2v-2L3,15v2zM3,9h2L5,7L3,7v2zM7,13h14v-2L7,11v2zM7,17h14v-2L7,15v2zM7,7v2h14" +
          "L21,7L7,7z",
        autoMirror = true,
      )

      val MenuBook: ImageVector by materialIcon(
        "AutoMirrored.Filled.MenuBook",
        "M21,5c-1.11,-0.35 -2.33,-0.5 -3.5,-0.5c-1.95,0 -4.05,0.4 -5.5,1.5c-1.45,-1.1 -3.55,-1.5 -5.5,-1.5" +
          "S2.45,4.9 1,6v14.65c0,0.25 0.25,0.5 0.5,0.5c0.1,0 0.15,-0.05 0.25,-0.05C3.1,20.45 5.05,20 6.5,20" +
          "c1.95,0 4.05,0.4 5.5,1.5c1.35,-0.85 3.8,-1.5 5.5,-1.5c1.65,0 3.35,0.3 4.75,1.05" +
          "c0.1,0.05 0.15,0.05 0.25,0.05c0.25,0 0.5,-0.25 0.5,-0.5V6C22.4,5.55 21.75,5.25 21,5zM21,18.5" +
          "c-1.1,-0.35 -2.3,-0.5 -3.5,-0.5c-1.7,0 -4.15,0.65 -5.5,1.5V8c1.35,-0.85 3.8,-1.5 5.5,-1.5" +
          "c1.2,0 2.4,0.15 3.5,0.5V18.5z",
        "M17.5,10.5c0.88,0 1.73,0.09 2.5,0.26V9.24C19.21,9.09 18.36,9 17.5,9c-1.7,0 -3.24,0.29 -4.5,0.83v1.66" +
          "C14.13,10.85 15.7,10.5 17.5,10.5z",
        "M13,12.49v1.66c1.13,-0.64 2.7,-0.99 4.5,-0.99c0.88,0 1.73,0.09 2.5,0.26V11.9" +
          "c-0.79,-0.15 -1.64,-0.24 -2.5,-0.24C15.8,11.66 14.26,11.96 13,12.49z",
        "M17.5,14.33c-1.7,0 -3.24,0.29 -4.5,0.83v1.66c1.13,-0.64 2.7,-0.99 4.5,-0.99c0.88,0 1.73,0.09 2.5,0.26" +
          "v-1.52C19.21,14.41 18.36,14.33 17.5,14.33z",
        autoMirror = true,
      )

      val StickyNote2: ImageVector by materialIcon(
        "AutoMirrored.Filled.StickyNote2",
        "M19,3H4.99C3.89,3 3,3.9 3,5l0.01,14c0,1.1 0.89,2 1.99,2h10l6,-6V5C21,3.9 20.1,3 19,3zM7,8h10v2H7V8z" +
          "M12,14H7v-2h5V14zM14,19.5V14h5.5L14,19.5z",
        autoMirror = true,
      )
    }
  }
}

private const val ICON_SIZE = 24f

private fun materialIcon(
  name: String,
  vararg paths: String,
  autoMirror: Boolean = false,
): Lazy<ImageVector> =
  lazy {
    val builder =
      ImageVector.Builder(
        name = name,
        defaultWidth = ICON_SIZE.dp,
        defaultHeight = ICON_SIZE.dp,
        viewportWidth = ICON_SIZE,
        viewportHeight = ICON_SIZE,
        autoMirror = autoMirror,
      )
    paths.forEach { path ->
      builder.addPath(
        pathData = addPathNodes(path),
        fill = SolidColor(Color.Black),
        strokeLineWidth = 1f,
        strokeLineJoin = StrokeJoin.Bevel,
        strokeLineMiter = 1f,
      )
    }
    builder.build()
  }
