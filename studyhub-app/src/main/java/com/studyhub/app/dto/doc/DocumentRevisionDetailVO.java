package com.studyhub.app.dto.doc;

import java.util.List;

/** 指定历史版本的可编辑文档内容。 */
public record DocumentRevisionDetailVO(DocumentRevisionSummaryVO version, String summary,
                                      String category, List<String> tags, String contentMd) {
}
