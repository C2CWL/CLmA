package com.clma.app.ui.pages.setting.scheduledjobs

internal fun selectedScheduledJobIds(ids: Set<String>, visibleIds: Set<String>): Set<String> =
    ids.intersect(visibleIds)

internal fun toggleScheduledJobSelection(ids: Set<String>, id: String): Set<String> =
    if (id in ids) ids - id else ids + id
