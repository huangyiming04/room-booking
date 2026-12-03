package roombooking.domain

data class Resource(
    val id: ResourceId,
    val name: String,
    val location: String? = null,
) {
    init {
        require(name.isNotBlank()) { "name must not be blank" }
    }
}
