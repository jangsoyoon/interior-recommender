package com.swacademy.interior.analysis.application.port.out

import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload

/** 업로드 사진 저장소. 지금은 로컬 폴더, 나중에 객체 저장소로 교체할 수 있다. */
interface PhotoStoragePort {
    /**
     * 저장하고, 워커가 읽을 수 있는 경로를 돌려준다.
     * 저장하기 전에 위치·촬영 정보(EXIF 등 메타데이터)를 모두 지운다. 사진으로 읽을 수 없으면 IllegalArgumentException
     */
    fun store(analysisId: String, kind: PhotoKind, photo: PhotoUpload): String

    /** store 가 돌려준 경로의 사진. 저장소 밖 경로나 없는 파일이면 null */
    fun read(path: String): StoredPhoto?

    /** 분석 하나에 딸린 사진(공간·분위기)을 모두 지운다. 이미 없으면 아무것도 하지 않는다 */
    fun deleteAll(analysisId: String)
}

enum class PhotoKind(val fileStem: String) { ROOM("room"), MOOD("mood") }

class StoredPhoto(
    val bytes: ByteArray,
    val contentType: String,
)
