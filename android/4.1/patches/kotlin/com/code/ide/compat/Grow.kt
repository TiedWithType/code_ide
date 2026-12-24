package com.code.ide.compat

import java.lang.reflect.Array as JArray

/**
 * Array growth helpers (port of the AOSP `GrowingArrayUtils` subset used by [PieceTableEditable]).
 * All `append`/`insert` helpers take the logical size [n] of the array and return the (possibly new) array.
 */
internal object Grow {

    @JvmStatic
    fun append(array: FloatArray, n: Int, value: Float): FloatArray {
        assert(n <= array.size)
        var out = array
        if (n + 1 > array.size) {
            out = newFloatArray(growSize(n))
            System.arraycopy(array, 0, out, 0, n)
        }
        out[n] = value
        return out
    }

    @JvmStatic
    fun append(array: IntArray, n: Int, value: Int): IntArray {
        assert(n <= array.size)
        var out = array
        if (n + 1 > array.size) {
            out = newIntArray(growSize(n))
            System.arraycopy(array, 0, out, 0, n)
        }
        out[n] = value
        return out
    }

    @JvmStatic
    fun append(array: LongArray, n: Int, value: Long): LongArray {
        assert(n <= array.size)
        var out = array
        if (n + 1 > array.size) {
            out = newLongArray(growSize(n))
            System.arraycopy(array, 0, out, 0, n)
        }
        out[n] = value
        return out
    }

    @JvmStatic
    fun <T> append(array: Array<T>, n: Int, value: T): Array<T> {
        assert(n <= array.size)
        var out = array
        if (n + 1 > array.size) {
            @Suppress("UNCHECKED_CAST")
            out = newArray(array.javaClass.componentType as Class<Any?>, growSize(n)) as Array<T>
            System.arraycopy(array, 0, out, 0, n)
        }
        out[n] = value
        return out
    }

    @JvmStatic
    fun append(array: BooleanArray, n: Int, value: Boolean): BooleanArray {
        assert(n <= array.size)
        var out = array
        if (n + 1 > array.size) {
            out = newBooleanArray(growSize(n))
            System.arraycopy(array, 0, out, 0, n)
        }
        out[n] = value
        return out
    }

    @JvmStatic
    fun <T> emptyArray(clazz: Class<T>): Array<T> {
        @Suppress("UNCHECKED_CAST")
        return JArray.newInstance(clazz, 0) as Array<T>
    }

    /** New capacity for an array that is full at [n] elements. */
    @JvmStatic
    fun growSize(n: Int): Int = if (n <= 4) 8 else n * 2

    @JvmStatic
    fun insert(array: IntArray, n: Int, index: Int, value: Int): IntArray {
        assert(n <= array.size)
        if (n + 1 <= array.size) {
            System.arraycopy(array, index, array, index + 1, n - index)
            array[index] = value
            return array
        }
        val out = newIntArray(growSize(n))
        System.arraycopy(array, 0, out, 0, index)
        out[index] = value
        System.arraycopy(array, index, out, index + 1, array.size - index)
        return out
    }

    @JvmStatic
    fun insert(array: LongArray, n: Int, index: Int, value: Long): LongArray {
        assert(n <= array.size)
        if (n + 1 <= array.size) {
            System.arraycopy(array, index, array, index + 1, n - index)
            array[index] = value
            return array
        }
        val out = newLongArray(growSize(n))
        System.arraycopy(array, 0, out, 0, index)
        out[index] = value
        System.arraycopy(array, index, out, index + 1, array.size - index)
        return out
    }

    @JvmStatic
    fun <T> insert(array: Array<T>, n: Int, index: Int, value: T): Array<T> {
        assert(n <= array.size)
        if (n + 1 <= array.size) {
            System.arraycopy(array, index, array, index + 1, n - index)
            array[index] = value
            return array
        }
        @Suppress("UNCHECKED_CAST")
        val out = newArray(array.javaClass.componentType as Class<Any?>, growSize(n)) as Array<T>
        System.arraycopy(array, 0, out, 0, index)
        out[index] = value
        System.arraycopy(array, index, out, index + 1, array.size - index)
        return out
    }

    @JvmStatic
    fun insert(array: BooleanArray, n: Int, index: Int, value: Boolean): BooleanArray {
        assert(n <= array.size)
        if (n + 1 <= array.size) {
            System.arraycopy(array, index, array, index + 1, n - index)
            array[index] = value
            return array
        }
        val out = newBooleanArray(growSize(n))
        System.arraycopy(array, 0, out, 0, index)
        out[index] = value
        System.arraycopy(array, index, out, index + 1, array.size - index)
        return out
    }

    @JvmStatic
    fun <T> newArray(clazz: Class<T>, n: Int): Array<T> {
        @Suppress("UNCHECKED_CAST")
        return JArray.newInstance(clazz, n) as Array<T>
    }

    @JvmStatic fun newBooleanArray(n: Int): BooleanArray = BooleanArray(n)
    @JvmStatic fun newFloatArray(n: Int): FloatArray = FloatArray(n)
    @JvmStatic fun newIntArray(n: Int): IntArray = IntArray(n)
    @JvmStatic fun newLongArray(n: Int): LongArray = LongArray(n)
}
