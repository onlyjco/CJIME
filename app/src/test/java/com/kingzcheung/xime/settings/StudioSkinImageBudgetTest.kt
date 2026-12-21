package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioSkinImageBudgetTest {

    @Test
    fun validatesSkinImageBoundsWithLongPixelBudget() {
        assertTrue(StudioSkinImageManager.isValidSkinImageBounds(1080, 720))
        assertTrue(StudioSkinImageManager.isValidSkinImageBounds(4096, 4096))
        assertFalse(StudioSkinImageManager.isValidSkinImageBounds(0, 100))
        assertFalse(StudioSkinImageManager.isValidSkinImageBounds(100, -1))
        assertFalse(StudioSkinImageManager.isValidSkinImageBounds(4097, 100))
        assertFalse(StudioSkinImageManager.isValidSkinImageBounds(50_000, 50_000))
        assertFalse(StudioSkinImageManager.isValidSkinImageBounds(Int.MAX_VALUE, 2))
    }

    @Test
    fun downsamplesOversizedImagesWhileKeepingNormalAssetsCrisp() {
        // Cropped normal background & key assets keep sample=1 (100% original resolution)
        assertEquals(
            1,
            StudioSkinImageManager.computeSampleSize(
                1080, 720,
                StudioSkinImageBucket.BACKGROUND.maxWidth, StudioSkinImageBucket.BACKGROUND.maxHeight,
            ),
        )
        assertEquals(
            1,
            StudioSkinImageManager.computeSampleSize(
                240, 280,
                StudioSkinImageBucket.KEY.maxWidth, StudioSkinImageBucket.KEY.maxHeight,
            ),
        )
        // 4096x4096 raw image is aggressively downsampled before pixel allocation
        val bgSample = StudioSkinImageManager.computeSampleSize(
            4096, 4096,
            StudioSkinImageBucket.BACKGROUND.maxWidth, StudioSkinImageBucket.BACKGROUND.maxHeight,
        )
        assertEquals(4, bgSample)
        assertTrue((4096 / bgSample) <= StudioSkinImageBucket.BACKGROUND.maxWidth)

        val keySample = StudioSkinImageManager.computeSampleSize(
            4096, 4096,
            StudioSkinImageBucket.KEY.maxWidth, StudioSkinImageBucket.KEY.maxHeight,
        )
        assertEquals(16, keySample)
        assertTrue((4096 / keySample) <= StudioSkinImageBucket.KEY.maxWidth)
    }

    @Test
    fun targetSizePreservesAspectRatioWithinBucket() {
        assertEquals(1080 to 720, StudioSkinImageManager.computeTargetSize(1080, 720, 1280, 1280))
        val (w, h) = StudioSkinImageManager.computeTargetSize(2000, 1000, 1280, 1280)
        assertEquals(1280, w)
        assertEquals(640, h)
    }

    @Test
    fun visibleCropRegionCropsPortraitForSpacebarWithoutLosingResolution() {
        // 9:16 竖图 (540x960) 铺满 3.7:1 空格键，居中裁出完整宽度 540px、高度约 146px 的横条。
        val center = StudioSkinImageManager.computeVisibleCropRegion(
            srcW = 540,
            srcH = 960,
            dstAspect = 3.7f,
            crop = StudioImageCropTransform.DEFAULT,
        )!!
        assertEquals(0, center.left)
        assertEquals(540, center.width)
        assertTrue(center.height in 145..148)
        assertTrue(center.top in 406..408)

        // 缩放 2x 并下移到底部（panY = -1f 时图像向上偏移，露出底部；panY = 1f 时露出顶部）
        val zoomedTop = StudioSkinImageManager.computeVisibleCropRegion(
            srcW = 540,
            srcH = 960,
            dstAspect = 3.7f,
            crop = StudioImageCropTransform(scale = 2f, panX = 0f, panY = 1f),
        )!!
        assertEquals(0, zoomedTop.top)
        assertEquals(270, zoomedTop.width)
        assertTrue(zoomedTop.height in 72..75)

        val zoomedBottom = StudioSkinImageManager.computeVisibleCropRegion(
            srcW = 540,
            srcH = 960,
            dstAspect = 3.7f,
            crop = StudioImageCropTransform(scale = 2f, panX = 0f, panY = -1f),
        )!!
        assertEquals(960, zoomedBottom.top + zoomedBottom.height)

        // scale < 1f（缩成贴纸留透明边）不走裁剪解码
        assertEquals(
            null,
            StudioSkinImageManager.computeVisibleCropRegion(
                srcW = 540,
                srcH = 960,
                dstAspect = 3.7f,
                crop = StudioImageCropTransform(scale = 0.6f),
            ),
        )
        assertEquals(0, StudioSkinImageManager.quantizeAspectCenti(3.7f, StudioImageCropTransform(scale = 0.6f)))
        assertEquals(370, StudioSkinImageManager.quantizeAspectCenti(3.72f, StudioImageCropTransform.DEFAULT))
    }
}
