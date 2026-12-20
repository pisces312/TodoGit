package com.pisces312.todogit.data.sql

import com.pisces312.todogit.data.sql.StringBuilderExtensions.join
import com.pisces312.todogit.data.sql.StringBuilderExtensions.orderBy
import com.pisces312.todogit.data.sql.StringBuilderExtensions.where

class QueryTemplate {
    private val criterions = ArrayList<Criterion>()
    private val joins = ArrayList<Join>()
    private val orders = ArrayList<Order>()

    fun join(vararg join: Join): QueryTemplate {
        joins.addAll(join)
        return this
    }

    fun where(criterion: Criterion): QueryTemplate {
        criterions.add(criterion)
        return this
    }

    fun orderBy(vararg order: Order): QueryTemplate {
        orders.addAll(order)
        return this
    }

    override fun toString() =
            StringBuilder()
                .join(joins)
                .where(criterions)
                .orderBy(orders)
                .toString()
}