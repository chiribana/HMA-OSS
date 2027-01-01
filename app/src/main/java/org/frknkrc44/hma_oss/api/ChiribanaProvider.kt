package org.frknkrc44.hma_oss.api

import android.content.pm.ApplicationInfo
import android.os.IBinder
import icu.nullptr.hidemyapplist.common.AppPresets
import icu.nullptr.hidemyapplist.common.JsonConfig
import icu.nullptr.hidemyapplist.service.ConfigManager
import icu.nullptr.hidemyapplist.service.ServiceClient
import org.json.JSONArray
import org.json.JSONObject

object ChiribanaProvider {
    private const val API_VERSION = 1
    private val serviceName: String
        get() = System.getenv("CHIRIBANA_PROVIDER_SERVICE") ?: "hma_oss_zygisk"

    @JvmStatic
    fun main(args: Array<String>) {
        val output = try {
            run(args)
        } catch (cause: Throwable) {
            val code = when (cause) {
                is NoSuchElementException -> "not_found"
                is IllegalArgumentException, is org.json.JSONException -> "invalid_value"
                else -> "provider_failed"
            }
            error(code, cause.message ?: cause.javaClass.simpleName)
        }
        println(output)
    }

    private fun run(args: Array<String>): String {
        require(args.size >= 2) { "capability and method are required" }
        val capability = args[0]
        val method = args[1]
        val params = args.drop(2)
        attachService()
        ConfigManager.init()
        val data = dispatch(capability, method, params)
        return JSONObject()
            .put("apiVersion", API_VERSION)
            .put("ok", true)
            .put("data", data ?: JSONObject.NULL)
            .toString()
    }

    private fun attachService() {
        val manager = Class.forName("android.os.ServiceManager")
        val binder = manager.getMethod("getService", String::class.java)
            .invoke(null, serviceName) as? IBinder
            ?: throw IllegalStateException("HMA service binder is unavailable")
        ServiceClient.attachBinder(binder)
    }

    private fun error(code: String, message: String): String =
        JSONObject()
            .put("apiVersion", API_VERSION)
            .put("ok", false)
            .put("error", JSONObject().put("code", code).put("message", message))
            .toString()

    private fun dispatch(capability: String, method: String, params: List<String>): Any? {
        return when (capability) {
            "apps" -> apps(method, params)
            "settings" -> settings(method, params)
            "status" -> status(method)
            "logs" -> logs(method)
            "hide.scope" -> hideScope(method, params)
            "hma.scope" -> hmaScope(method, params)
            "hma.rules" -> hmaRules(method, params)
            "hma.templates" -> hmaTemplates(method, params)
            "hma.settings-templates" -> hmaSettingsTemplates(method, params)
            "hma.presets" -> hmaPresets(method, params)
            "hma.defaults" -> hmaDefaults(method, params)
            "hma.hooks" -> hmaHooks(method, params)
            "hma.stats" -> hmaStats(method)
            "hma.sync" -> hmaSync(method)
            "backup" -> backup(method, params)
            else -> throw NoSuchElementException("unknown capability: $capability")
        }
    }

    private fun apps(method: String, params: List<String>): Any {
        val config = ConfigManager.getRawConfig(false)
        return when (method) {
            "list" -> {
                val packages = (ServiceClient.getPackageNames(0) ?: emptyArray<String>()).sorted()
                val states = JSONObject()
                config.scope.keys.forEach { states.put(it, JSONObject().put("enabled", true)) }
                JSONObject()
                    .put("value", JSONArray().apply { packages.forEach { put(it) } })
                    .put("states", states)
            }
            "detail" -> {
                val pkg = requirePackage(params)
                val info = ServiceClient.getPackageInfo(pkg, 0)
                    ?: throw NoSuchElementException("package not installed: $pkg")
                val appInfo: ApplicationInfo? = info.applicationInfo
                val path = appInfo?.sourceDir ?: ""
                JSONObject()
                    .put("package", pkg)
                    .put("enabled", ConfigManager.isHideEnabled(pkg))
                    .put("system", appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
                    .put("uid", appInfo?.uid ?: 0)
                    .put("path", path)
            }
            else -> throw IllegalArgumentException("unsupported apps method: $method")
        }
    }

    private fun settings(method: String, params: List<String>): Any {
        return when (method) {
            "values" -> JSONObject()
                .put("forceMountData", ConfigManager.forceMountData)
                .put("disableActivityLaunchProtection", ConfigManager.disableActivityLaunchProtection)
                .put("altAppDataIsolation", ConfigManager.altAppDataIsolation)
                .put("altVoldAppDataIsolation", ConfigManager.altVoldAppDataIsolation)
                .put("skipSystemAppDataIsolation", ConfigManager.skipSystemAppDataIsolation)
                .put("detailLog", ConfigManager.detailLog)
                .put("errorOnlyLog", ConfigManager.errorOnlyLog)
                .put("maxLogSize", ConfigManager.maxLogSize)
            "set" -> {
                require(params.size >= 2) { "setting key and value are required" }
                val key = params[0]
                val raw = params[1]
                when (key) {
                    "forceMountData" -> ConfigManager.forceMountData = parseBoolean(raw)
                    "disableActivityLaunchProtection" -> ConfigManager.disableActivityLaunchProtection = parseBoolean(raw)
                    "altAppDataIsolation" -> ConfigManager.altAppDataIsolation = parseBoolean(raw)
                    "altVoldAppDataIsolation" -> ConfigManager.altVoldAppDataIsolation = parseBoolean(raw)
                    "skipSystemAppDataIsolation" -> ConfigManager.skipSystemAppDataIsolation = parseBoolean(raw)
                    "detailLog" -> ConfigManager.detailLog = parseBoolean(raw)
                    "errorOnlyLog" -> ConfigManager.errorOnlyLog = parseBoolean(raw)
                    "maxLogSize" -> {
                        val value = raw.toIntOrNull()
                            ?: throw IllegalArgumentException("expected non-negative integer")
                        require(value >= 0) { "expected non-negative integer" }
                        ConfigManager.maxLogSize = value
                    }
                    else -> throw IllegalArgumentException("unknown HMA setting: $key")
                }
                JSONObject().put("key", key).put("value", if (raw == "true" || raw == "false") raw.toBoolean() else raw.toIntOrNull() ?: raw)
            }
            else -> throw IllegalArgumentException("unsupported settings method: $method")
        }
    }

    private fun status(method: String): Any {
        require(method == "get") { "unsupported status method: $method" }
        return JSONObject()
            .put("service", serviceName)
            .put("workMode", ServiceClient.getManagerWorkMode())
            .put("serviceVersion", ServiceClient.getServiceVersion())
            .put("serviceVersionName", ServiceClient.getServiceVersionName() ?: "")
            .put("filterCount", ServiceClient.getFilterCount())
    }

    private fun logs(method: String): Any {
        return when (method) {
            "read" -> {
                val value = ServiceClient.logs
                JSONObject()
                    .put("value", value)
                    .put("size", value.toByteArray(Charsets.UTF_8).size)
                    .put("lines", value.lines().size)
                    .put("truncated", false)
            }
            "clear" -> {
                ServiceClient.clearLogs()
                JSONObject().put("cleared", true)
            }
            else -> throw IllegalArgumentException("unsupported logs method: $method")
        }
    }

    private fun hideScope(method: String, params: List<String>): Any {
        require(method == "set") { "unsupported hide.scope method: $method" }
        require(params.size >= 2) { "package and enabled are required" }
        val pkg = requirePackage(params)
        val enabled = parseBoolean(params[1])
        ConfigManager.setAppConfig(pkg, if (enabled) JsonConfig.AppConfig() else null)
        return JSONObject().put("package", pkg).put("enabled", enabled)
    }

    private fun hmaScope(method: String, params: List<String>): Any {
        val scope = ConfigManager.getRawConfig(false).scope
        return when (method) {
            "list" -> {
                val packages = scope.keys.sorted()
                JSONObject()
                    .put("packages", JSONArray().apply { packages.forEach { put(it) } })
                    .put("count", packages.size)
            }
            "get" -> {
                val pkg = requirePackage(params)
                JSONObject().put("package", pkg).put("enabled", scope.containsKey(pkg))
            }
            "set" -> {
                require(params.size >= 2) { "package and enabled are required" }
                val pkg = requirePackage(params)
                val enabled = parseBoolean(params[1])
                ConfigManager.setAppConfig(pkg, if (enabled) JsonConfig.AppConfig() else null)
                JSONObject().put("package", pkg).put("enabled", enabled)
            }
            else -> throw IllegalArgumentException("unsupported hma.scope method: $method")
        }
    }

    private fun hmaRules(method: String, params: List<String>): Any {
        return when (method) {
            "get" -> {
                val pkg = requirePackage(params)
                val app = ConfigManager.getAppConfig(pkg)
                    ?: throw NoSuchElementException("app rule not found: $pkg")
                JSONObject().put("package", pkg).put("config", JSONObject(app.toString()))
            }
            "set" -> {
                require(params.size >= 2) { "package and rule config are required" }
                val pkg = requirePackage(params)
                ConfigManager.getAppConfig(pkg) ?: throw NoSuchElementException("app rule not found: $pkg")
                val app = JsonConfig.AppConfig.parse(params[1])
                ConfigManager.setAppConfig(pkg, app)
                JSONObject().put("package", pkg).put("config", JSONObject(app.toString()))
            }
            "reset" -> {
                val pkg = requirePackage(params)
                ConfigManager.getAppConfig(pkg) ?: throw NoSuchElementException("app rule not found: $pkg")
                ConfigManager.setAppConfig(pkg, null)
                JSONObject().put("package", pkg).put("removed", true)
            }
            else -> throw IllegalArgumentException("unsupported hma.rules method: $method")
        }
    }

    private fun hmaTemplates(method: String, params: List<String>): Any {
        val templates = ConfigManager.getRawConfig(false).templates
        return when (method) {
            "list" -> {
                val result = JSONObject()
                templates.forEach { (name, template) -> result.put(name, JSONObject(template.toString())) }
                JSONObject().put("templates", result)
            }
            "get" -> {
                require(params.isNotEmpty()) { "template name is required" }
                val name = params[0]
                val template = templates[name] ?: throw NoSuchElementException("template not found: $name")
                JSONObject().put("name", name).put("template", JSONObject(template.toString()))
            }
            "save" -> {
                require(params.size >= 2) { "template name and body are required" }
                ConfigManager.updateTemplate(params[0], JsonConfig.Template.parse(params[1]))
                JSONObject().put("name", params[0]).put("template", JSONObject(params[1]))
            }
            "delete" -> {
                require(params.isNotEmpty()) { "template name is required" }
                require(ConfigManager.hasTemplate(params[0])) { "template not found: ${params[0]}" }
                ConfigManager.deleteTemplate(params[0])
                JSONObject().put("name", params[0]).put("removed", true)
            }
            "rename" -> {
                require(params.size >= 2) { "old and new template names are required" }
                require(ConfigManager.hasTemplate(params[0])) { "template not found: ${params[0]}" }
                ConfigManager.renameTemplate(params[0], params[1])
                JSONObject().put("from", params[0]).put("to", params[1])
            }
            "unapply" -> {
                require(params.size >= 2) { "template name and package are required" }
                val name = params[0]
                val pkg = requirePackage(params.drop(1), 0)
                val applied = ConfigManager.getTemplateAppliedAppList(name).toMutableSet()
                applied.remove(pkg)
                ConfigManager.updateTemplateAppliedApps(name, applied.toList())
                JSONObject().put("template", name).put("package", pkg).put("applied", JSONArray(applied.toList()))
            }
            "apply" -> {
                require(params.size >= 2) { "template name and package are required" }
                val name = params[0]
                val pkg = requirePackage(params.drop(1), 0)
                require(ConfigManager.hasTemplate(name)) { "template not found: $name" }
                ConfigManager.getAppConfig(pkg) ?: throw NoSuchElementException("app rule not found: $pkg")
                val applied = ConfigManager.getTemplateAppliedAppList(name).toMutableSet()
                applied.add(pkg)
                ConfigManager.updateTemplateAppliedApps(name, applied.toList())
                JSONObject().put("template", name).put("package", pkg).put("applied", JSONArray(applied.toList()))
            }
            else -> throw IllegalArgumentException("unsupported hma.templates method: $method")
        }
    }

    private fun hmaSettingsTemplates(method: String, params: List<String>): Any {
        val templates = ConfigManager.getRawConfig(false).settingsTemplates
        return when (method) {
            "list" -> {
                val result = JSONObject()
                templates.forEach { (name, template) -> result.put(name, JSONObject(template.toString())) }
                JSONObject().put("templates", result)
            }
            "get" -> {
                require(params.isNotEmpty()) { "template name is required" }
                val name = params[0]
                val template = templates[name] ?: throw NoSuchElementException("settings template not found: $name")
                JSONObject().put("name", name).put("template", JSONObject(template.toString()))
            }
            "save" -> {
                require(params.size >= 2) { "template name and body are required" }
                ConfigManager.updateSettingTemplate(params[0], JsonConfig.SettingsTemplate.parse(params[1]))
                JSONObject().put("name", params[0]).put("template", JSONObject(params[1]))
            }
            "delete" -> {
                require(params.isNotEmpty()) { "template name is required" }
                require(ConfigManager.getSettingTemplateList().any { it.name == params[0] }) { "settings template not found: ${params[0]}" }
                ConfigManager.deleteSettingTemplate(params[0])
                JSONObject().put("name", params[0]).put("removed", true)
            }
            "rename" -> {
                require(params.size >= 2) { "old and new template names are required" }
                require(ConfigManager.getSettingTemplateList().any { it.name == params[0] }) { "settings template not found: ${params[0]}" }
                ConfigManager.renameSettingTemplate(params[0], params[1])
                JSONObject().put("from", params[0]).put("to", params[1])
            }
            "unapply" -> {
                require(params.size >= 2) { "template name and package are required" }
                val name = params[0]
                val pkg = requirePackage(params.drop(1), 0)
                val applied = ConfigManager.getSettingTemplateAppliedAppList(name).toMutableSet()
                applied.remove(pkg)
                ConfigManager.updateSettingTemplateAppliedApps(name, applied.toList())
                JSONObject().put("template", name).put("package", pkg).put("applied", JSONArray(applied.toList()))
            }
            "apply" -> {
                require(params.size >= 2) { "template name and package are required" }
                val name = params[0]
                val pkg = requirePackage(params.drop(1), 0)
                require(ConfigManager.getSettingTemplateList().any { it.name == name }) { "settings template not found: $name" }
                ConfigManager.getAppConfig(pkg) ?: throw NoSuchElementException("app rule not found: $pkg")
                val applied = ConfigManager.getSettingTemplateAppliedAppList(name).toMutableSet()
                applied.add(pkg)
                ConfigManager.updateSettingTemplateAppliedApps(name, applied.toList())
                JSONObject().put("template", name).put("package", pkg).put("applied", JSONArray(applied.toList()))
            }
            else -> throw IllegalArgumentException("unsupported hma.settings-templates method: $method")
        }
    }

    private fun hmaPresets(method: String, params: List<String>): Any {
        val presets = AppPresets.instance
        return when (method) {
            "list" -> {
                val names = presets.presetNames.sorted()
                JSONObject().put("presets", JSONArray().apply { names.forEach { put(it) } })
            }
            "get" -> {
                require(params.isNotEmpty()) { "preset name is required" }
                val name = params[0]
                val preset = presets.getPresetByName(name) ?: throw NoSuchElementException("preset not found: $name")
                JSONObject().put("name", name).put("packages", JSONArray().apply { preset.packages.sorted().forEach { put(it) } })
            }
            "apply" -> {
                require(params.size >= 2) { "preset name and package are required" }
                val name = params[0]
                val pkg = requirePackage(params.drop(1), 0)
                presets.getPresetByName(name) ?: throw NoSuchElementException("preset not found: $name")
                val app = ConfigManager.getAppConfig(pkg) ?: throw NoSuchElementException("app rule not found: $pkg")
                app.applyPresets.add(name)
                ConfigManager.setAppConfig(pkg, app)
                JSONObject().put("preset", name).put("package", pkg).put("applied", JSONArray(app.applyPresets.toList()))
            }
            "refresh" -> {
                ServiceClient.reloadPresetsFromScratch()
                JSONObject().put("refreshed", true)
            }
            else -> throw IllegalArgumentException("unsupported hma.presets method: $method")
        }
    }

    private fun hmaDefaults(method: String, params: List<String>): Any {
        return when (method) {
            "get" -> JSONObject().put("defaultConfig", ConfigManager.defaultConfig?.let { JSONObject(it.toString()) } ?: JSONObject.NULL)
            "set" -> {
                require(params.isNotEmpty()) { "default config is required" }
                ConfigManager.defaultConfig = if (params[0] == "null") null else JsonConfig.AppConfig.parse(params[0])
                JSONObject().put("defaultConfig", if (params[0] == "null") JSONObject.NULL else JSONObject(params[0]))
            }
            else -> throw IllegalArgumentException("unsupported hma.defaults method: $method")
        }
    }

    private fun hmaHooks(method: String, params: List<String>): Any {
        return when (method) {
            "list" -> JSONObject().put("disabledHooks", JSONArray().apply {
                ConfigManager.disabledHooks.forEach { put(JSONObject(it.toString())) }
            })
            "set" -> {
                require(params.isNotEmpty()) { "hooks array is required" }
                val array = JSONArray(params[0])
                val hooks = (0 until array.length()).map {
                    JsonConfig.HookItem.parse(array.getJSONObject(it).toString())
                }
                ConfigManager.disabledHooks = hooks
                JSONObject().put("disabledHooks", array)
            }
            else -> throw IllegalArgumentException("unsupported hma.hooks method: $method")
        }
    }

    private fun hmaStats(method: String): Any {
        return when (method) {
            "get" -> {
                val raw = ServiceClient.getDetailedFilterStats() ?: "{}"
                val stats = runCatching { JSONObject(raw) }.getOrElse { JSONObject().put("raw", raw) }
                JSONObject().put("stats", stats)
            }
            "clear" -> {
                ServiceClient.clearFilterStats()
                JSONObject().put("cleared", true)
            }
            else -> throw IllegalArgumentException("unsupported hma.stats method: $method")
        }
    }

    private fun hmaSync(method: String): Any {
        require(method == "reload") { "unsupported hma.sync method: $method" }
        ServiceClient.reloadPresetsFromScratch()
        ServiceClient.reloadConfigFromFile()
        return JSONObject().put("reloaded", true)
    }

    private fun backup(method: String, params: List<String>): Any {
        return when (method) {
            "export" -> JSONObject().put("config", JSONObject(ConfigManager.getRawConfig(false).toString()))
            "restore", "import" -> {
                require(params.isNotEmpty()) { "backup config is required" }
                ConfigManager.importConfig(params[0])
                JSONObject().put("restored", true)
            }
            else -> throw IllegalArgumentException("unsupported backup method: $method")
        }
    }

    private fun requirePackage(params: List<String>, index: Int = 0): String {
        require(params.size > index) { "package is required" }
        val pkg = params[index]
        require(Regex("[A-Za-z0-9._-]+").matches(pkg)) { "invalid package" }
        return pkg
    }

    private fun parseBoolean(value: String): Boolean = when (value) {
        "true" -> true
        "false" -> false
        else -> throw IllegalArgumentException("expected boolean")
    }
}
