package app.rayclient

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

internal enum class SubscriptionFailure {
    HTML, FORMAT, JSON_FORMAT, DNS, TIMEOUT, TLS, CONNECTION, DOWNLOAD, STORAGE, ACTIVE_SERVER, HTTP, QUEUE, JSON_ADDRESS, INCOMPLETE, JSON_EMPTY
}

/**
 * UI messages for subscription failures. Never include server-controlled response
 * content, headers, exception messages or subscription URLs in user-visible errors.
 */
internal class SubscriptionHttpFailure(val code: Int) : java.io.IOException()

internal object SubscriptionErrorText {
    fun unsupportedReason(contentType: String?): SubscriptionFailure {
        val type = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        return when (type) {
            "text/html", "application/xhtml+xml" -> SubscriptionFailure.HTML
            "application/json" -> SubscriptionFailure.JSON_FORMAT
            else -> SubscriptionFailure.FORMAT
        }
    }

    fun downloadReason(error: Exception): SubscriptionFailure = when (error) {
        is SubscriptionHttpFailure -> SubscriptionFailure.HTTP
        is UnknownHostException -> SubscriptionFailure.DNS
        is SocketTimeoutException -> SubscriptionFailure.TIMEOUT
        is SSLException -> SubscriptionFailure.TLS
        is ConnectException -> SubscriptionFailure.CONNECTION
        else -> SubscriptionFailure.DOWNLOAD
    }

    fun reasonText(reason: SubscriptionFailure): String = when (reason) {
        SubscriptionFailure.HTML -> "Вместо списка серверов получена HTML-страница. Проверьте адрес подписки."
        SubscriptionFailure.JSON_FORMAT -> "В подписке нет поддерживаемых серверов (JSON-ответ). Проверьте формат подписки."
        SubscriptionFailure.FORMAT -> "В подписке нет поддерживаемых серверов. Проверьте формат подписки."
        SubscriptionFailure.DNS -> "Не удалось найти адрес сервера подписки. Проверьте DNS и сеть."
        SubscriptionFailure.TIMEOUT -> "Превышено время ожидания ответа подписки."
        SubscriptionFailure.TLS -> "Не удалось установить защищённое HTTPS-соединение. Проверьте сертификат и дату устройства."
        SubscriptionFailure.CONNECTION -> "Не удалось подключиться к серверу подписки."
        SubscriptionFailure.DOWNLOAD -> "Не удалось загрузить подписку. Проверьте адрес и доступность сервера."
        SubscriptionFailure.STORAGE -> "Не удалось сохранить обновление подписки."
        SubscriptionFailure.ACTIVE_SERVER -> "Обновление не применено: выбранный сервер исчез из подписки. Отключите VPN и повторите обновление."
        SubscriptionFailure.HTTP -> "Сервис подписки вернул ошибку HTTP."
        SubscriptionFailure.QUEUE -> "Очередь обновления подписок заполнена. Повторите позже."
        SubscriptionFailure.JSON_ADDRESS -> "JSON-режим: нужен адрес https://"
        SubscriptionFailure.INCOMPLETE -> "Ответ содержит неподдерживаемые записи и не включает прежние серверы. Обновление не применено."
        SubscriptionFailure.JSON_EMPTY -> "В ответе /json нет поддерживаемых авто-серверов."
    }

    fun unsupportedResponse(contentType: String?): String = reasonText(unsupportedReason(contentType))
    fun downloadFailure(error: Exception): String = reasonText(downloadReason(error))
}
