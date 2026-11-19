package com.axzydev.checklab.home

/*
 * Respuestas reales de `GET /dashboard/<widget>` sobre los datos demo (`tm_demo`),
 * recortadas a pocos registros. Traen campos que el inicio no usa a propósito:
 * el decoder debe ignorarlos.
 */

const val ATTENDANCE_TODAY = """{"date":"2026-11-18","timezone":"America/Mexico_City","scope":"ALL",
"counts":{"PRESENT":26,"LATE":2,"NOT_ARRIVED":2,"NOT_YET":0,"REST":13,"NO_SCHEDULE":0,"UNLINKED":0,"onSite":11,"people":43},
"rows":[
{"userId":"u1","name":"Andrés Chávez Álvarez","employeeNumber":"0121","departmentId":"d1","departmentName":"Almacén",
"status":"LATE","onSite":true,"entryAt":"2026-11-18T15:12:00.000Z","exitAt":null,"lateMin":12,
"shift":"08:00-17:00","scheduledStartAt":"2026-11-18T15:00:00.000Z"},
{"userId":"u2","name":"Guadalupe Ramírez Rodríguez","employeeNumber":"0127","departmentId":"d2","departmentName":"Ventas",
"status":"NOT_ARRIVED","onSite":false,"entryAt":null,"exitAt":null,"lateMin":0,
"shift":"09:00-18:00","scheduledStartAt":"2026-11-18T16:00:00.000Z"},
{"userId":"u3","name":"Ricardo Salinas","employeeNumber":null,"departmentId":null,"departmentName":null,
"status":"PRESENT","onSite":true,"entryAt":"2026-11-18T14:55:00.000Z","exitAt":null,"lateMin":0,
"shift":null,"scheduledStartAt":"2026-11-18T15:00:00.000Z"}]}"""

const val PEOPLE = """{"date":"2026-11-18","timezone":"America/Mexico_City","active":40,
"hiresThisMonth":2,"departuresThisMonth":1,
"birthdays":[{"userId":"u4","name":"Valeria Ibarra Contreras","departmentName":"Almacén","date":"2026-11-20"}],
"anniversaries":[{"userId":"u5","name":"María Pérez","departmentName":"Ventas","date":"2026-11-19","years":3}],
"disciplinaryThisMonth":{"count":1,"latest":[{"id":"a1","reason":"Retardo","date":"2026-11-10","userId":"u2","name":"Guadalupe Ramírez Rodríguez"}]}}"""

const val HR_RECORDS = """{"summary":{"employees":40,"complete":31,"missingRequired":5,"missingDocuments":2,"missingFields":7},
"rows":[{"userId":"u2","name":"Guadalupe Ramírez Rodríguez","employeeNumber":"0127","jobTitle":"Vendedora",
"departmentId":"d2","departmentName":"Ventas",
"missingRequired":[{"id":"doc1","name":"Acta de nacimiento"}],"missingDocuments":[],"missingFields":["curp"],
"requiredDocuments":[{"id":"doc1","name":"Acta de nacimiento","delivered":false}],"otherDocuments":[],"filledFields":["rfc"]}]}"""

const val OVERTIME_WEEK = """{"range":{"start":"2026-11-16T06:00:00.000Z","end":"2026-11-23T06:00:00.000Z",
"timezone":"America/Mexico_City","days":["2026-11-16","2026-11-17"]},
"extraMin":120,"approvedExtraMin":45,"pendingExtraMin":75,"rejectedExtraMin":0,
"topPending":[{"userId":"u1","name":"Andrés Chávez Álvarez","departmentName":"Almacén","pendingExtraMin":45},
{"userId":"u2","name":"Guadalupe Ramírez Rodríguez","departmentName":null,"pendingExtraMin":30}]}"""

const val SETUP_GAPS = """{"unlinkedClockNumbers":2,"personalWithoutClock":4,"personalWithoutSchedule":8}"""
