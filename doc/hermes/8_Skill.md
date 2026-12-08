# Skill 管理：集中存储与软链接
> 背景：可能已经在多个 Agent 里安装过 Skill。Hermes 装了一份，ChatGPT 也装了一份，Claude Code 又装了一份。问题是这些 Skill 散落在各自的目录里，重复、不同步、改一处漏多处。

- 解决办法：集中存储 + 软链接

- 思路
1. 建一个集中的 Skill 目录
2. 所有的 Skill 只存在这一份
3. 哪个 Agent 需要，用软链接指过去 

## 建集中目录



## 软连接
>  软链接 vs 复制
- 如果你用 cp 复制一份过去，那就是两个独立的副本，改一个不影响另一个。软链接不同，它只是一个「指向」。无论多少个 Agent 链接过来，底层只有一份真实文件。改一处，所有地方同步。

```cmd
—— 搬走原件
mv ~/.hermes/skills/frontend-design /mnt/e/2026_01/my-skills/
mv ~/.hermes/skills/kami /mnt/e/2026_01/my-skills/

建软链
ln -s ~/my-skills/frontend-design ~/.hermes/skills/frontend-design
ln -s /mnt/e/2026_01/my-skills/frontend-design ~/.hermes/skills/frontend-design

验证指向：
readlink -f ~/.hermes/skills/frontend-design

// 查看hermes的skill列表
hermes skills list
```


## 用 Git 托管你的 Skill 库

## 只链接你需要的
- 不要把所有 Skill 都原封不动地全部软链接到一个 Agent 下面去。
- Skill 拷贝得越多，Agent 的负担就越大
- 正确的做法是：你需要什么 Skill，就软链接什么 Skill。 给 Hermes 链接 5 个他常用的，给 ChatGPT 链接 3 个它常用的，而不是把整个库都链过去



# ppt 画廊

## ppt相关skill
- html-ppt，36套主题（将）
- kami，9套主题

```text
我的 Skill 都在 ~/my-skills/ 目录下。帮我做一个单文件 HTML 画廊网页，浏览我所有 PPT 主题 Skill 的视觉风格。

要求：

自动扫描我的 Skill 目录，找到所有和 PPT 主题相关的 Skill
准备一份统一底稿（封面 + 数据页 + 金句页），中英文各一份
让每个 Skill 各自用底稿生成预览 PPT，集中展示在画廊里
支持按技能分类筛选，支持 Light/Dark 模式切换
点击卡片可以全屏预览幻灯片
```


# 自动化PPT视频
> 把一篇有结构的文章，丢给 Hermes，让他在真正理解内容的情况下，为我们自动生成 PPT、搭配动画、自动合成语音、校对字幕，最后烧录成视频。

## PPT视频与普通视频
> PPT视频和普通视频的区别。PPT 视频通常更接近于传统的 PPT，主要用来讲解知识、商业计划、产品介绍，你就可以把它当做是一个有语音的 PPT。
- 而普通的视频更接近于 AIGC 产出的视频，里面有人物、有场景、有镜头语言。以现在 AI 的能力，能把 PPT 视频自动化就很不错了。不要奢望能自动化 AIGC 视频。

一篇文章要变成视频，大致会经过这样一条链路：
`原稿 → 分页 → 画面（动效） → 口播 → 字幕 → 录制 → 导出`


## 文字直接生成视频
> 问题： 如何让hermes读懂了内容再去根据内容设计画面，而不是再文档外包了一层视频壳子？

- 给 Hermes 输入一条指令：请把这篇文章做成一支知识讲解视频。首先根据内容生成 PPT，并配上语音旁白和字幕，最后导出mp4 视频。

> Hermes 会生成页面，也会合成音频，也能导出一个视频文件。但他多半只是“生成”，谈不上“制作”。

生成出来的幻灯片，往往只是把文章切成几页。标题放上去，下面列几条要点。声音按页面念一遍，字幕跟在底部。视频可以播放，但还是这个问题，这是念文章，不是 PPT 视频。

普通生成指令肯定做不出好的 PPT 视频。它不会先证明自己读懂了原稿，也不会先写清楚每一页要让观众明白什么，更不会判断哪些内容该上屏、哪些内容只适合留在声音里。

少了这些中间环节，AI 很容易把视频做成一份自动翻页的文档。


## film-forge skill


## 声音克隆
- IndexTTS2（B 站开源），https://github.com/index-tts/index-tts（推）
- CosyVoice2（阿里开源），https://github.com/FunAudioLLM/CosyVoice
- Fish Speech，https://github.com/fishaudio/fish-speech（轻量）