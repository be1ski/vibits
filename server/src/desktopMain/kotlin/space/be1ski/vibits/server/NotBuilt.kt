package space.be1ski.vibits.server

import space.be1ski.vibits.contract.ApiError

/** Stands where a part is still missing; [input] is what the part will get. */
internal fun notBuilt(vararg input: Any): Nothing = throw Refusal(ApiError.Defect("Not built yet, ${input.size} inputs unused"))
