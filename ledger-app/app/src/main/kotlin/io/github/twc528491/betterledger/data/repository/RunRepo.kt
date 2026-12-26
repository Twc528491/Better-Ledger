package io.github.twc528491.betterledger.data.repository

import kotlinx.coroutines.CancellationException

/** 仓库方法统一的返回方式：异常变成失败的 [Result]，取消照常向上抛。 */
internal inline fun <T> runRepo(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
