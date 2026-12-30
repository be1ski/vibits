package space.be1ski.vibits.feature.habits.domain.model

sealed interface DailyMemoChange {
  data class Create(
    val content: String,
  ) : DailyMemoChange

  data class Update(
    val name: String,
    val content: String,
  ) : DailyMemoChange

  data class Delete(
    val name: String,
  ) : DailyMemoChange
}
