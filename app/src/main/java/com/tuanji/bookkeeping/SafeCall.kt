package com.tuanji.bookkeeping

import kotlinx.coroutines.CancellationException

/** 与 runCatching 类似，但协程取消必须继续向上传递，不能被当成普通失败吞掉。 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (err: CancellationException) {
    throw err
} catch (err: Throwable) {
    Result.failure(err)
}
