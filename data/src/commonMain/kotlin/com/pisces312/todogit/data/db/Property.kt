package com.pisces312.todogit.data.db

import com.pisces312.todogit.data.sql.Field

class Property internal constructor(val name: String, expression: String) : Field(expression) {

    constructor(table: Table, columnName: String) : this(columnName, "${table.name()}.$columnName")
}