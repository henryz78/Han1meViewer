package org.junit

typealias Test = kotlin.test.Test

/** app 单元测试用到的 JUnit4 断言 */
object Assert {
    fun assertEquals(expected: Any?, actual: Any?) = kotlin.test.assertEquals(expected, actual)
    fun assertTrue(condition: Boolean) = kotlin.test.assertTrue(condition)
    fun assertTrue(message: String, condition: Boolean) = kotlin.test.assertTrue(condition, message)
    fun assertFalse(condition: Boolean) = kotlin.test.assertFalse(condition)
    fun assertFalse(message: String, condition: Boolean) = kotlin.test.assertFalse(condition, message)
    fun assertNull(value: Any?) = kotlin.test.assertNull(value)
}
