/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.model;

/** 趋势图上的一个桶。 */
public class BucketPoint {

    public final String label;

    public final long value;

    public BucketPoint(String label, long value) {
        this.label = label;
        this.value = value;
    }
}
