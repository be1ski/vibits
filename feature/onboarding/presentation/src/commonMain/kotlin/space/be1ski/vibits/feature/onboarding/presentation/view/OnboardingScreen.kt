package space.be1ski.vibits.feature.onboarding.presentation.view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.msg_habit_name_required
import space.be1ski.vibits.core.strings.generated.msg_save_failed
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.theme.AppColors
import space.be1ski.vibits.core.ui.theme.resolve
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingError
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingState
import space.be1ski.vibits.feature.onboarding.presentation.state.OnboardingStep

@Composable
fun OnboardingScreen(
  state: OnboardingState,
  onAction: (OnboardingAction) -> Unit,
  modifier: Modifier = Modifier,
) {
  LaunchedEffect(Unit) {
    onAction(OnboardingAction.Navigation.StartOnboarding)
  }

  Surface(
    modifier =
      modifier
        .fillMaxSize()
        .windowInsetsPadding(onboardingInsets),
    color = AppColors.background.resolve(),
  ) {
    Box(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.TopCenter,
    ) {
      OnboardingStepContent(state, onAction)
    }
  }
}

private val ONBOARDING_MAX_WIDTH = 480.dp
private val LOW_WINDOW_HEIGHT = 480.dp

/**
 * The edges that a step keeps clear of. In a low window not `safeDrawing`, which includes the keyboard: Android already moves the
 * window for it there, and a step that also shrinks pushes the focused field out of sight.
 */
private val onboardingInsets: WindowInsets
  @Composable get() =
    if (LocalWindowInfo.current.containerDpSize.height < LOW_WINDOW_HEIGHT) {
      WindowInsets.systemBars.union(WindowInsets.displayCutout)
    } else {
      WindowInsets.safeDrawing
    }

private val OnboardingError.message: StringResource
  get() =
    when (this) {
      OnboardingError.HabitNameRequired -> Res.string.msg_habit_name_required
      OnboardingError.SaveFailed -> Res.string.msg_save_failed
    }

@Composable
private fun OnboardingStepContent(
  state: OnboardingState,
  onAction: (OnboardingAction) -> Unit,
) {
  val screenModifier = Modifier.widthIn(max = ONBOARDING_MAX_WIDTH).fillMaxSize()
  val errorMessage = state.error?.let { stringResource(it.message) }
  when (state.currentStep) {
    OnboardingStep.Welcome -> {
      WelcomeScreen(
        onContinue = { onAction(OnboardingAction.Navigation.Continue) },
        onSkip = { onAction(OnboardingAction.Navigation.Skip) },
        modifier = screenModifier,
      )
    }

    OnboardingStep.ChoosePreset -> {
      ChoosePresetScreen(
        presets = state.presets,
        selectedPresetId = state.selectedPresetId,
        isCreating = state.isCreatingHabit,
        errorMessage = errorMessage,
        onSelectPreset = { presetId, localizedName ->
          onAction(OnboardingAction.Preset.SelectPreset(presetId, localizedName))
        },
        onContinue = { onAction(OnboardingAction.Navigation.Continue) },
        onBack = { onAction(OnboardingAction.Navigation.Back) },
        modifier = screenModifier,
      )
    }

    OnboardingStep.HabitSetup -> {
      HabitSetupScreen(
        selectedPresetId = state.selectedPresetId,
        presets = state.presets,
        habitName = state.habitName,
        selectedColor = state.selectedColor,
        isCreating = state.isCreatingHabit,
        errorMessage = errorMessage,
        onUpdateName = { onAction(OnboardingAction.Habit.UpdateHabitName(it)) },
        onColorChange = { onAction(OnboardingAction.Habit.UpdateHabitColor(it)) },
        onCreate = { onAction(OnboardingAction.Habit.CreateHabit) },
        onBack = { onAction(OnboardingAction.Navigation.Back) },
        modifier = screenModifier,
      )
    }

    OnboardingStep.Success -> {
      SuccessScreen(
        isFinishing = state.isFinishingOnboarding,
        errorMessage = errorMessage,
        onMarkFirstCheckIn = { onAction(OnboardingAction.Completion.MarkFirstCheckIn) },
        onGoToDashboard = { onAction(OnboardingAction.Completion.GoToDashboard) },
        modifier = screenModifier,
      )
    }
  }
}

/** Stays out of the scrolled content of a step, so a low window does not hide it. */
@Composable
internal fun StepErrorText(
  text: String,
  textAlign: TextAlign,
  modifier: Modifier = Modifier,
) {
  Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = AppColors.errorColor.resolve(),
    textAlign = textAlign,
    modifier = modifier.padding(bottom = Indent.s),
  )
}
