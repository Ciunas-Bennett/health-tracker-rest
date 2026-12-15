package ie.setu.domain

import com.fasterxml.jackson.annotation.JsonIgnore

data class User (var id: Int,
                 val name:String,
                 val email:String,
                 // never serialized in API responses; existing rows may have none
                 @JsonIgnore val passwordHash: String? = null)
