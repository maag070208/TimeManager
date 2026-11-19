package com.axzydev.checklab.clocks

/*
 * Respuestas con la forma real del API (recortadas) para
 * `POST /schedules/attendance/time-clock`, `POST /time-clock/report[/export]` y
 * `GET /departments`. Los días de la semana y las horas en la zona
 * America/Mexico_City (UTC-6) se eligieron para cubrir comida, retardo,
 * entrada abierta y salida al día siguiente.
 */

const val ATTENDANCE_PEOPLE = """{
"data":[
{"employeeId":"puntual","employeeName":"Ana Puntual","employeeNumber":"0100","jobTitle":"Cajera",
"departmentId":"d1","departmentName":"Oficina","active":true,"linked":true,
"days":[
{"date":"2026-11-02","status":"ATTENDED","entryAt":"2026-11-02T15:55:00.000Z","exitAt":"2026-11-03T00:05:00.000Z",
"lunchStartAt":"2026-11-02T19:00:00.000Z","lunchEndAt":"2026-11-02T20:00:00.000Z","workedMinutes":486,"lateMinutes":0,"onSite":false,"incident":null},
{"date":"2026-11-03","status":"LATE","entryAt":"2026-11-03T16:12:00.000Z","exitAt":null,
"lunchStartAt":null,"lunchEndAt":null,"workedMinutes":300,"lateMinutes":12,"onSite":true,"incident":null},
{"date":"2026-11-04","status":"ATTENDED","entryAt":"2026-11-04T15:50:00.000Z","exitAt":"2026-11-05T00:00:00.000Z",
"lunchStartAt":null,"lunchEndAt":null,"workedMinutes":490,"lateMinutes":0,"onSite":false,"incident":"ENTRY_WITHOUT_EXIT"},
{"date":"2026-11-05","status":"PENDING","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null},
{"date":"2026-11-06","status":"REST","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null},
{"date":"2026-11-07","status":"NO_INFO","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null},
{"date":"2026-11-08","status":"PENDING","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null}],
"workedMinutes":1276,"onSite":true,"hasRecords":true,"lateDays":1,"absences":0,"withoutExit":1,"withoutEntry":0},
{"employeeId":"falta","employeeName":"Beto Falta","employeeNumber":"0101","jobTitle":null,
"departmentId":null,"departmentName":null,"active":false,"linked":false,
"days":[
{"date":"2026-11-02","status":"ABSENCE","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null},
{"date":"2026-11-03","status":"ABSENCE","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null},
{"date":"2026-11-04","status":"PENDING","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null},
{"date":"2026-11-05","status":"PENDING","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null},
{"date":"2026-11-06","status":"PENDING","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null},
{"date":"2026-11-07","status":"REST","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null},
{"date":"2026-11-08","status":"PENDING","entryAt":null,"exitAt":null,"lunchStartAt":null,"lunchEndAt":null,
"workedMinutes":0,"lateMinutes":0,"onSite":false,"incident":null}],
"workedMinutes":0,"onSite":false,"hasRecords":false,"lateDays":0,"absences":2,"withoutExit":0,"withoutEntry":0}],
"total":2,
"summary":{"people":2,"withRecords":1,"withoutRecords":1,"onSite":1,"workedMinutes":786,"lateDays":1,"absences":1,
"withoutExit":0,"withoutEntry":0,
"range":{"start":"2026-11-02T06:00:00.000Z","end":"2026-11-09T06:00:00.000Z","timezone":"America/Mexico_City",
"period":"WEEK","days":["2026-11-02","2026-11-03","2026-11-04","2026-11-05","2026-11-06","2026-11-07","2026-11-08"],
"today":"2026-11-05"}},
"page":1,"pageIndex":0,"totalPages":1,"totalCount":2,"limit":50,"hasPreviousPage":false,"hasNextPage":false}"""

const val ATTENDANCE_DEPARTMENTS = """[
{"id":"d1","name":"Oficina","active":true,"subareas":[{"id":"s1","name":"Caja"}],"_count":{"users":12}},
{"id":"d2","name":"Almacén","active":true,"subareas":[]}]"""

const val ATTENDANCE_SESSIONS = """{"data":[
{"id":"s1","employeeId":"puntual","employeeName":"Ana Puntual","employeeNumber":"0100","jobTitle":"Cajera",
"departmentId":"d1","departmentName":"Oficina","active":true,"date":"2026-11-03",
"entryAt":"2026-11-03T16:12:00.000Z","exitAt":"2026-11-03T19:00:00.000Z","workedMinutes":168,"incident":null,"crossesMidnight":false,"linked":true},
{"id":"s2","employeeId":"puntual","employeeName":"Ana Puntual","employeeNumber":"0100","jobTitle":"Cajera",
"departmentId":"d1","departmentName":"Oficina","active":true,"date":"2026-11-03",
"entryAt":"2026-11-03T20:00:00.000Z","exitAt":null,"workedMinutes":0,"incident":"OPEN_ENTRY","crossesMidnight":false,"linked":true}],
"total":2,"summary":{"peopleTotal":1,"peopleWithRecords":1,"peopleWithoutRecords":0,"peopleInside":1,"totalWorkedMinutes":168,"totalIncidents":1,
"range":{"start":"2026-11-03T06:00:00.000Z","end":"2026-11-04T06:00:00.000Z","timezone":"America/Mexico_City","period":"DAY"}}}"""

const val ATTENDANCE_EXPORT = """{"data":[
{"id":"s1","employeeId":"puntual","employeeName":"Ana Puntual","employeeNumber":"0100","jobTitle":"Cajera",
"departmentId":"d1","departmentName":"Oficina","active":true,"date":"2026-11-02",
"entryAt":"2026-11-02T15:55:00.000Z","exitAt":"2026-11-03T00:05:00.000Z","workedMinutes":486,"incident":null,"crossesMidnight":false},
{"id":"s2","employeeId":"falta","employeeName":"Beto \"El\" Falta","employeeNumber":"0101","jobTitle":null,
"departmentId":null,"departmentName":null,"active":true,"date":"2026-11-03",
"entryAt":null,"exitAt":null,"workedMinutes":0,"incident":"EXIT_WITHOUT_ENTRY","crossesMidnight":false}],
"total":2,
"summary":{"people":2,"withRecords":1,"withoutRecords":1,"onSite":1,"workedMinutes":786,"lateDays":1,"absences":1,
"withoutExit":0,"withoutEntry":0,
"range":{"start":"2026-11-02T06:00:00.000Z","end":"2026-11-09T06:00:00.000Z","timezone":"America/Mexico_City",
"period":"WEEK","days":["2026-11-02","2026-11-03","2026-11-04","2026-11-05","2026-11-06","2026-11-07","2026-11-08"],
"today":"2026-11-05"}}}"""

const val ATTENDANCE_PEOPLE_MORE = """{"data":[
{"employeeId":"nueva","employeeName":"Carla Nueva","employeeNumber":"0102","active":true,"linked":true,
"days":[],"workedMinutes":0,"onSite":false,"hasRecords":false,"lateDays":0,"absences":0,"withoutExit":0,"withoutEntry":0}],
"total":3,"summary":{"people":3,"withRecords":1,"withoutRecords":2,
"range":{"start":"2026-11-02T06:00:00.000Z","end":"2026-11-09T06:00:00.000Z","timezone":"America/Mexico_City",
"period":"WEEK","days":["2026-11-02","2026-11-03","2026-11-04","2026-11-05","2026-11-06","2026-11-07","2026-11-08"],
"today":"2026-11-05"}}}"""
