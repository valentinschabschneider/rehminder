package android.database

/**
 * Replaces the class of the same name in the empty Android library that tests run with, which drops the message. Room
 * reads the message to find out that a row already exists.
 */
open class SQLException @JvmOverloads constructor(message: String? = null, cause: Throwable? = null) :
    RuntimeException(message, cause)
