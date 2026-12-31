package com.qingyun.intelligentqa.api.admin;

import java.util.List;

public record KbPageResponse<T>(List<T> items, long total, int page, int size) {
}
