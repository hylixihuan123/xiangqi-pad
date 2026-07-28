package com.sojourners.xiangqi

import java.io.File
import java.security.MessageDigest

/**
 * 铁子引擎工具类
 * 提供 Java 层获取机器码的功能（与引擎 license.cpp 逻辑一致）
 * JNI 相关方法已废弃，改用进程模式通信
 */
object Engine {

    private const val TAG = "IronEngine"

    /**
     * 直接读取系统文件获取机器码（无需初始化引擎）
     * 格式：XXXX-XXXX-XXXX-XXXX（16字符）
     */
    fun getMachineCodeFromSystem(): String {
        try {
            val raw = getHardwareRaw()
            if (raw.isEmpty()) {
                android.util.Log.e(TAG, "无法读取硬件信息")
                return ""
            }

            // SHA256哈希
            val md = MessageDigest.getInstance("SHA-256")
            val hash = md.digest(raw.toByteArray())

            // 取前8字节，分成4组uint16
            val g = IntArray(4)
            for (i in 0 until 4) {
                val hi = hash[i * 2].toInt() and 0xFF
                val lo = hash[i * 2 + 1].toInt() and 0xFF
                g[i] = (hi shl 8) or lo
            }

            // 格式化为 XXXX-XXXX-XXXX-XXXX
            return String.format("%04X-%04X-%04X-%04X", g[0], g[1], g[2], g[3])
        } catch (e: Exception) {
            android.util.Log.e(TAG, "获取机器码失败: ${e.message}", e)
            return ""
        }
    }

    /**
     * 读取硬件原始信息（与引擎 license.cpp get_hardware_raw() 逻辑一致）
     * 必须读取相同的字段，否则机器码不匹配
     */
    private fun getHardwareRaw(): String {
        val sb = StringBuilder()

        // 读取 /proc/cpuinfo（与 license.cpp 一致，提取所有关键行）
        try {
            val cpuinfo = File("/proc/cpuinfo")
            if (cpuinfo.exists()) {
                cpuinfo.readLines().forEach { line ->
                    if (line.startsWith("Features") ||
                        line.startsWith("CPU implementer") ||
                        line.startsWith("CPU architecture") ||
                        line.startsWith("CPU variant") ||
                        line.startsWith("CPU part") ||
                        line.startsWith("CPU revision") ||
                        line.startsWith("Hardware")) {
                        sb.append(line).append("\n")
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.w(TAG, "读取 cpuinfo 失败: ${e.message}")
        }

        // 读取 boot_id
        try {
            val bootid = File("/proc/sys/kernel/random/boot_id")
            if (bootid.exists()) {
                sb.append(bootid.readText().trim())
            }
        } catch (e: Exception) {
            android.util.Log.w(TAG, "读取 boot_id 失败: ${e.message}")
        }

        // 读取 build.prop 中的 fingerprint
        try {
            val buildprop = File("/system/build.prop")
            if (buildprop.exists()) {
                buildprop.readLines().forEach { line ->
                    if (line.startsWith("ro.build.fingerprint=")) {
                        sb.append(line).append("\n")
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.w(TAG, "读取 build.prop 失败: ${e.message}")
        }

        return sb.toString()
    }
}