package com.jseasycount.ocrpack;

/**
 * 主包 ↔ 资源包的唯一接口。
 *
 * <p>只传「压缩好的 JPEG 字节」，回「文字行 + 坐标」，不传 Bitmap、不走文件：
 * 一方面避开 Binder 事务上限（1MB），另一方面资源包里根本不需要落盘，
 * 图片从主包内存进、文字回主包内存出。</p>
 *
 * <p>返回格式：首行 {@code v1\t宽\t高}，其后每行 {@code 文本\tleft\ttop\tright\tbottom}。
 * 用纯文本协议而不是 Parcelable：解析逻辑全在主包，以后加字段不需要两包同时升级。</p>
 */
interface IOcrPack {

    String recognize(in byte[] jpeg);

}
