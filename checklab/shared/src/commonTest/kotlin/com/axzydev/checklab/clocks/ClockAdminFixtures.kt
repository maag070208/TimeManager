package com.axzydev.checklab.clocks

/*
 * Respuestas con la forma real del módulo time-clock (recortadas) para las
 * pruebas del bloque E. Cubren dashboard, equipos, inspección, vinculación,
 * personas, padrón y catálogo de bajas.
 */

const val CLOCK_STATUS = """{"configured":true,"inProgress":null,"importJob":null,"devices":[
{"clockSerial":"MOCK-SERIAL-0001","name":"Andén 3 · Entrada de personal","url":"https://192.168.1.132",
"countsAttendance":true,"writeEnabled":false,"username":"admin","hasCredentials":true,
"apiKeyPrefix":"tmc_ab12","model":"DS-K1T343","lastSerialNo":1204,"syncedAt":"2026-11-18T14:47:39.972Z",
"punches":842,"lastPunch":"2026-11-18T14:40:00.000Z","inProgress":null,
"lastRun":{"ok":true,"clockSerial":"MOCK-SERIAL-0001","startedAt":"2026-11-18T14:45:00.000Z",
"finishedAt":"2026-11-18T14:47:39.972Z","readCount":12,"newCount":12,"lastSerialNo":1204,"error":null},
"pausedByCredentials":false},
{"clockSerial":"MOCK-SERIAL-0002","name":"Oficina central","url":"https://192.168.1.140",
"countsAttendance":false,"writeEnabled":true,"username":null,"hasCredentials":false,
"apiKeyPrefix":null,"model":null,"lastSerialNo":0,"syncedAt":null,"punches":0,"lastPunch":null,
"inProgress":null,"lastRun":{"ok":false,"clockSerial":"MOCK-SERIAL-0002",
"startedAt":"2026-11-18T14:45:00.000Z","finishedAt":"2026-11-18T14:45:02.000Z",
"readCount":0,"newCount":0,"lastSerialNo":null,"error":"connect ECONNREFUSED"},"pausedByCredentials":false}]}"""

const val CLOCK_SUMMARY_ADMIN = """{"generatedAt":"2026-11-18T14:47:39.972Z","timezone":"America/Mexico_City",
"roster":{"suspicious":false,"pendingRemovals":1,"reappeared":1,"unlinked":2},
"alerts":[{"code":"UNLINKED","severity":"info","count":2},{"code":"PENDING_REMOVALS","severity":"warning","count":1}],
"clocks":[{"serial":"MOCK-SERIAL-0001","name":"Andén 3 · Entrada de personal","countsAttendance":true,
"connection":"ONLINE","lastReadAt":"2026-11-18T14:47:35.000Z","lastSyncAt":"2026-11-18T14:47:39.972Z",
"lastSyncOk":true,"device":{"serialNumber":"MOCK-SERIAL-0001"},"counts":null,"punchesToday":3,
"hourly":[{"hour":6,"count":1,"people":[{"employeeNumber":"0121","name":"Andrés Chávez"}]}],
"recentPunches":[{"occurredAt":"2026-11-18T14:40:00.000Z","employeeNumber":"0121","name":"ANDRES CHAVEZ","method":"FACE"},
{"occurredAt":"2026-11-18T14:05:00.000Z","employeeNumber":"0127","name":"GUADALUPE RAMIREZ","method":"CARD"}],
"alerts":[]},
{"serial":"MOCK-SERIAL-0002","name":"Oficina central","countsAttendance":false,
"connection":"NO_RESPONSE","lastReadAt":null,"lastSyncAt":null,"lastSyncOk":false,
"punchesToday":0,"hourly":[],"recentPunches":[],"alerts":[{"code":"NO_RESPONSE","severity":"critical"}]}]}"""

const val CLOCK_SETTINGS = """{"clockSerial":"MOCK-SERIAL-0001","readAt":"2026-11-18T14:50:00.000Z",
"device":{"name":"Entrada andén","model":"DS-K1T343","firmware":"V3.2.1","mac":"44:19:b6:12:aa:bb"},
"hour":{"localTime":"2026-11-18T08:50:12-06:00","mode":"NTP","zone":"CST+6:00:00","driftSeconds":3},
"people":{"total":43,"withFace":40,"withFingerprint":12,"withCard":8}}"""

const val CLOCK_SYNC_HISTORY = """{"clockSerial":"MOCK-SERIAL-0001","events":[
{"id":"e1","clockSerial":"MOCK-SERIAL-0001","trigger":"MANUAL","ok":true,
"startedAt":"2026-11-18T14:45:00.000Z","finishedAt":"2026-11-18T14:47:39.972Z",
"readCount":12,"newCount":12,"lastSerialNo":1204,"error":null},
{"id":"e2","clockSerial":"MOCK-SERIAL-0001","trigger":"AUTO","ok":false,
"startedAt":"2026-11-18T14:40:00.000Z","finishedAt":"2026-11-18T14:40:02.000Z",
"readCount":0,"newCount":0,"lastSerialNo":null,"error":"connect ECONNREFUSED"}],
"summary":{"attempts":2,"okCount":1,"failCount":1,"failuresInARow":0,
"lastOkAt":"2026-11-18T14:47:39.972Z","lastFailAt":"2026-11-18T14:40:02.000Z","lastError":"connect ECONNREFUSED"}}"""

const val CLOCK_INSPECT_OVERVIEW = """{"clock":{"serialNumber":"MOCK-SERIAL-0001","name":"Andén 3","url":"https://192.168.1.132"},
"device":{"serialNumber":"MOCK-SERIAL-0001","model":"DS-K1T343","deviceName":"Entrada andén",
"firmwareVersion":"V3.2.1","macAddress":"44:19:b6:12:aa:bb"},
"time":{"localTime":"2026-11-18T08:50:12-06:00","timeMode":"NTP","timeZone":"CST+6:00:00"},
"counts":{"userNumber":43,"bindFaceUserNumber":40,"bindFingerprintUserNumber":12,"bindCardUserNumber":8}}"""

const val CLOCK_INSPECT_USERS = """{"total":43,"shown":2,"people":[
{"employeeNumber":"0121","name":"ANDRES CHAVEZ"},{"employeeNumber":"0127","name":"GUADALUPE RAMIREZ"}]}"""

const val CLOCK_INSPECT_CARDS = """{"total":2,"shown":2,"cards":[
{"cardNo":"1001","employeeNumber":"0121","cardType":"normal"},{"cardNo":"1002","employeeNumber":"0127","cardType":"normal"}]}"""

const val CLOCK_INSPECT_EVENTS = """{"total":2,"shown":2,"events":[
{"serialNo":1204,"time":"2026-11-18T08:40:00-06:00","minor":75,"employeeNumber":"0121","name":"ANDRES CHAVEZ"},
{"serialNo":1203,"time":"2026-11-18T08:05:00-06:00","minor":1,"employeeNumber":"0127","name":"GUADALUPE RAMIREZ"}]}"""

const val CLOCK_INSPECT_CAMERA = """{"inputs":[{"id":1,"name":"Entrada"}],"streams":[{"id":"101","name":"principal"}],
"playback":{"mode":"http","url":"https://192.168.1.132/mock/video/camera-test.mp4"}}"""

const val CLOCK_EMPLOYEES_PAGE = """{"data":[
{"employeeNumber":"0121","name":"ANDRES CHAVEZ","punches":120,"lastPunch":"2026-11-18T14:40:00.000Z",
"link":{"userId":"u1","name":"Andrés Chávez Álvarez","employeeNumber":"0121","active":true},"suggestion":null},
{"employeeNumber":"0127","name":"GUADALUPE RAMIREZ","punches":90,"lastPunch":"2026-11-18T14:05:00.000Z",
"link":null,"suggestion":{"userId":"u2","name":"Guadalupe Ramírez Rodríguez","employeeNumber":"0127","active":true,"confidence":"HIGH"}},
{"employeeNumber":"0999","name":"PERSONA DESCONOCIDA","punches":4,"lastPunch":"2026-11-17T13:00:00.000Z",
"link":null,"suggestion":null}],
"total":3,"page":1,"pageIndex":0,"totalPages":1,"totalCount":3,"limit":200,
"hasPreviousPage":false,"hasNextPage":false,
"summary":{"total":3,"linkedCount":1,"withoutLink":2,"registrationSuggestions":1}}"""

const val CLOCK_SYSTEM_USERS = """[{"id":"u1","username":"andres.chavez","name":"Andrés Chávez Álvarez",
"employeeNumber":"0121","active":true,"curp":"no lo usa la app"},
{"id":"u2","username":"guadalupe.ramirez","name":"Guadalupe Ramírez Rodríguez","employeeNumber":"0127","active":true},
{"id":"u3","username":"baja.temporal","name":"Baja Temporal","employeeNumber":"0300","active":false}]"""

const val CLOCK_LINK_RESULT = """{"employeeNumber":"0127","name":"GUADALUPE RAMIREZ","punches":90,
"lastPunch":"2026-11-18T14:05:00.000Z",
"link":{"userId":"u2","name":"Guadalupe Ramírez Rodríguez","employeeNumber":"0127","active":true},"suggestion":null}"""

const val CLOCK_PEOPLE = """{"people":[
{"employeeNumber":"0121","name":"ANDRES CHAVEZ","userId":"u1","cards":["1001"]},
{"employeeNumber":"0999","name":"PERSONA DESCONOCIDA","userId":null,"cards":[]}],
"cards":[{"cardNo":"1001","employeeNumber":"0121","cardType":"normal"}]}"""

const val CLOCK_UNIFIED = """{"clocks":[{"serial":"MOCK-SERIAL-0001","name":"Andén 3","error":null},
{"serial":"MOCK-SERIAL-0002","name":"Oficina central","error":"connect ECONNREFUSED"}],
"people":[{"employeeNumber":"0121","name":"ANDRES CHAVEZ","presentIn":["MOCK-SERIAL-0001"]},
{"employeeNumber":"0127","name":"GUADALUPE RAMIREZ","presentIn":["MOCK-SERIAL-0001","MOCK-SERIAL-0002"]}]}"""

const val CLOCK_ROSTER = """{"lastRun":{"id":"run1","trigger":"MANUAL","startedAt":"2026-11-18T14:45:00.000Z",
"finishedAt":"2026-11-18T14:47:39.972Z","ok":true,"suspicious":false,"added":1,"removalPending":1,
"cancelled":0,"reappeared":1,
"perClock":[{"serial":"MOCK-SERIAL-0001","ok":true,"count":43,"error":null}]},
"unlinked":[{"employeeNumber":"0999","name":"PERSONA DESCONOCIDA","clocks":["Andén 3"]}],
"pendingRemovals":[{"employeeNumber":"0127","userId":"u2","userName":"Guadalupe Ramírez Rodríguez",
"missingSince":"2026-11-15T06:00:00.000Z"}],
"reappeared":[{"employeeNumber":"0143","userId":"u5","userName":"Valeria Ibarra Contreras",
"reappearedAt":"2026-11-17T15:00:00.000Z"}]}"""

const val CLOCK_ROSTER_RUN = """{"ok":true,"suspicious":false,"added":1,"removalPending":1,"cancelled":0,"reappeared":1,
"newCount":0,"perClock":[{"serial":"MOCK-SERIAL-0001","ok":true,"count":43,"error":null}]}"""

const val CLOCK_REMOVAL_CATEGORIES = """[{"id":"cat1","key":"RESIGNATION","name":"Renuncia","active":true},
{"id":"cat2","key":"ABSENCE","name":"Abandono de empleo","active":true}]"""

const val CLOCK_REGISTER_RESULT = """{"clockSerial":"MOCK-SERIAL-0003","name":"Bodega","url":"https://192.168.1.150",
"countsAttendance":true,"writeEnabled":false,"username":null,"hasCredentials":false,"apiKeyPrefix":null,
"model":"DS-K1T343","lastSerialNo":0,"syncedAt":null,"punches":0,"lastPunch":null,"inProgress":null,
"lastRun":null,"pausedByCredentials":false}"""

const val CLOCK_API_KEY = """{"clockSerial":"MOCK-SERIAL-0001","apiKey":"tmc_live_abc123","prefix":"tmc_live","createdAt":"2026-11-18T15:00:00.000Z"}"""

const val CLOCK_PROGRESS = """{"startedAt":"2026-11-18T15:00:00.000Z","readCount":120,"newCount":110,"remaining":880,"total":1000}"""
