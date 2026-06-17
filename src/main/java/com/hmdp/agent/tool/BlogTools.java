package com.hmdp.agent.tool;

import com.hmdp.dto.Result;
import com.hmdp.entity.Blog;
import com.hmdp.service.IBlogService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 笔记/点评相关工具集
 *
 * 面试要点：
 * - Blog 就是用户的探店笔记，包含文字点评 + 图片
 * - 热门笔记排序依据是点赞数 liked
 * - 通过工具暴露给大模型，让 Agent 能回答"最近什么店火""这个店有什么评价"
 */
@Slf4j
@Component
public class BlogTools {

    @Resource
    private IBlogService blogService;

    /**
     * 查询热门笔记（按点赞数排序）
     * 对应面试中的"帮我看看最近什么店比较火"
     */
    @Tool("查询热门探店笔记：按点赞数降序排列，了解最近热门的餐厅和用户评价")
    public String queryHotBlogs(
            @P("页码，从1开始，默认1") Integer current) {

        log.info("[Agent Tool] queryHotBlogs called: current={}", current);
        if (current == null) current = 1;

        Result result = blogService.queryHotBlog(current);
        if (!result.getSuccess() || result.getData() == null) {
            return "暂无热门笔记数据";
        }

        @SuppressWarnings("unchecked")
        List<Blog> blogs = (List<Blog>) result.getData();
        if (blogs.isEmpty()) {
            return "暂无热门笔记";
        }

        StringBuilder sb = new StringBuilder("🔥 热门探店笔记 TOP" + blogs.size() + "：\n\n");
        for (int i = 0; i < blogs.size(); i++) {
            Blog b = blogs.get(i);
            String title = b.getTitle();
            if (title.length() > 40) title = title.substring(0, 40) + "...";
            sb.append(String.format(
                    "%d. %s\n   👍%d点赞 | 💬%d评论 | 作者:%s | ID:%d\n\n",
                    i + 1, title,
                    b.getLiked(), b.getComments() != null ? b.getComments() : 0,
                    b.getName(), b.getId()
            ));
        }
        return sb.toString();
    }

    /**
     * 查询单个笔记详情
     */
    @Tool("查询探店笔记详情：获取笔记的完整内容、点赞数、评论数和作者信息")
    public String getBlogDetail(
            @P("笔记ID，数字类型") Long blogId) {

        log.info("[Agent Tool] getBlogDetail called: id={}", blogId);
        Result result = blogService.queryBlogById(blogId);
        if (!result.getSuccess() || result.getData() == null) {
            return "未找到ID为 " + blogId + " 的笔记";
        }

        Blog blog = (Blog) result.getData();
        return String.format(
                "📝 %s\n" +
                "✍️ 作者：%s | 👍%d点赞 | 💬%d评论\n" +
                "📄 内容：%s\n" +
                "🆔 笔记ID：%d",
                blog.getTitle(),
                blog.getName(), blog.getLiked(),
                blog.getComments() != null ? blog.getComments() : 0,
                truncate(blog.getContent(), 300),
                blog.getId()
        );
    }

    /**
     * 查询笔记的点赞排行榜
     */
    @Tool("查询某篇笔记的点赞用户排行榜（TOP5），了解谁点赞了这篇笔记")
    public String getBlogLikers(
            @P("笔记ID，数字类型") Long blogId) {

        log.info("[Agent Tool] getBlogLikers called: id={}", blogId);
        Result result = blogService.queryBlogLikes(blogId);
        if (!result.getSuccess() || result.getData() == null) {
            return "该笔记暂无点赞";
        }

        @SuppressWarnings("unchecked")
        List<Object> likers = (List<Object>) result.getData();
        if (likers.isEmpty()) {
            return "该笔记暂无点赞";
        }

        return "👍 最近点赞用户（TOP" + likers.size() + "）：" +
               likers.stream()
                     .map(Object::toString)
                     .collect(Collectors.joining("、"));
    }

    // ===== 辅助方法 =====

    private String truncate(String text, int maxLen) {
        if (text == null) return "无";
        return text.length() > maxLen ? text.substring(0, maxLen) + "..." : text;
    }
}
