package tr.yanlisdefterim

import org.json.JSONArray
import org.json.JSONObject

data class ReviewCheckpoint(val run: ReviewRun, val lastRating: ReviewReceipt? = null) {
    fun encode(): String = JSONObject()
        .put("remaining", JSONArray(run.remaining))
        .put("reviewed", run.reviewed)
        .put("practice", run.practice)
        .put("fromCoach", run.fromCoach)
        .put("ended", run.ended)
        .put("missed", JSONArray(run.missed))
        .put("lastId", run.lastRatedId ?: JSONObject.NULL)
        .put("receipt", lastRating?.let {
            JSONObject()
                .put("id", it.id).put("answer", it.answer).put("event", it.eventKey)
                .put("result", it.result.name)
                .put("previousStreak", it.previous.streak).put("previousDay", it.previous.dueDay ?: JSONObject.NULL)
                .put("nextStreak", it.next.streak).put("nextDay", it.next.dueDay ?: JSONObject.NULL)
        } ?: JSONObject.NULL)
        .toString()

    companion object {
        fun decode(payload: String): ReviewCheckpoint? = runCatching {
            val json = JSONObject(payload)
            val run = ReviewRun(
                remaining = json.ids("remaining"),
                reviewed = json.getInt("reviewed"),
                practice = json.getBoolean("practice"),
                ended = json.getBoolean("ended"),
                missed = json.ids("missed"),
                lastRatedId = json.nullableLong("lastId"),
                fromCoach = json.optBoolean("fromCoach"),
            )
            val lastRating = json.optJSONObject("receipt")?.let {
                ReviewReceipt(
                    it.getLong("id"), it.getString("answer"), it.getString("event"),
                    ReviewResult.valueOf(it.getString("result")), false,
                    ReviewSchedule(it.getInt("previousStreak"), it.nullableLong("previousDay")),
                    ReviewSchedule(it.getInt("nextStreak"), it.nullableLong("nextDay")),
                )
            }
            ReviewCheckpoint(run, lastRating)
        }.getOrNull()

        private fun JSONObject.ids(name: String) = getJSONArray(name).let { list ->
            List(list.length()) { list.getLong(it) }
        }

        private fun JSONObject.nullableLong(name: String) = if (isNull(name)) null else getLong(name)
    }
}
