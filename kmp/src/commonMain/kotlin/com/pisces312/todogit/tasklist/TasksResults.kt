package com.pisces312.todogit.tasklist

sealed class TasksResults {
    data object Loading : TasksResults()
    data class Results(val tasks: SectionedDataSource) : TasksResults()
}
