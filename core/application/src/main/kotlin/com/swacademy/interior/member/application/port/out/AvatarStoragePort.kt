package com.swacademy.interior.member.application.port.out

/** 프로필 사진 저장소. 지금은 로컬 폴더 */
interface AvatarStoragePort {
    /**
     * 위치·촬영 정보를 지우고 정사각형 작은 사진으로 저장한 뒤 경로를 돌려준다 (바꿀 때마다 새 경로).
     * 사진으로 읽을 수 없으면 IllegalArgumentException
     */
    fun store(memberId: String, bytes: ByteArray): String

    /** store 가 돌려준 경로의 사진. 저장소 밖이거나 없는 파일이면 null */
    fun read(path: String): StoredAvatar?

    /** 이미 없으면 아무것도 하지 않는다 */
    fun delete(path: String)
}

class StoredAvatar(
    val bytes: ByteArray,
    val contentType: String,
)
