package com.qingyun.intelligentqa.kb;

import java.util.List;

public record KbPageResult<T>(List<T> items, long total, int page, int size) {
}
