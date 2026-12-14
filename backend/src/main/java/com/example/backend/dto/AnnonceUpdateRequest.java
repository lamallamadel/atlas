package com.example.backend.dto;

import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public class AnnonceUpdateRequest {

    @Size(max = 500, message = "Title must not exceed 500 characters")
    private String title;

    @Size(max = 10000, message = "Description must not exceed 10000 characters")
    private String description;

    @Size(max = 100, message = "Category must not exceed 100 characters")
    private String category;

    private AnnonceType type;

    @Size(max = 500, message = "Address must not exceed 500 characters")
    private String address;

    @DecimalMin(
            value = "0.0",
            inclusive = true,
            message = "Surface must be greater than or equal to 0")
    private Double surface;

    @Size(max = 255, message = "City must not exceed 255 characters")
    private String city;

    @DecimalMin(
            value = "0.0",
            inclusive = true,
            message = "Price must be greater than or equal to 0")
    private BigDecimal price;

    @Size(max = 3, message = "Currency must not exceed 3 characters")
    private String currency;

    private AnnonceStatus status;

    private List<String> photos;

    private Map<String, Object> rulesJson;

    private Map<String, Object> meta;

    @Min(0)
    @Max(100)
    private Integer rooms;

    @Min(0)
    @Max(100)
    private Integer bedrooms;

    @Min(0)
    @Max(100)
    private Integer bathrooms;

    @Min(-5)
    @Max(200)
    private Integer floor;

    @Min(0)
    @Max(200)
    private Integer totalFloors;

    @Min(1800)
    @Max(2100)
    private Integer yearBuilt;

    private Boolean furnished;

    /**
     * Caractéristiques à effacer (rooms, bedrooms, bathrooms, floor, totalFloors, yearBuilt,
     * furnished, propertyCondition, landSurface) : un champ absent reste inchangé.
     */
    @Size(max = 20)
    private java.util.List<String> clearFields;

    @Size(max = 1000)
    private String videoUrl;

    @Size(max = 1000)
    private String virtualTourUrl;

    @Size(max = 20)
    private String propertyCondition;

    @DecimalMin("0.0")
    private Double landSurface;

    @Size(max = 30)
    private List<String> features;

    @DecimalMin("-90.0")
    @DecimalMax("90.0")
    private Double latitude;

    @DecimalMin("-180.0")
    @DecimalMax("180.0")
    private Double longitude;

    @Pattern(regexp = "EXACT|APPROXIMATE")
    private String locationPrecision;

    @Size(max = 255)
    private String district;

    /** Efface le point (latitude, longitude, précision). */
    private Boolean clearLocation;

    public AnnonceUpdateRequest() {}

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public AnnonceType getType() {
        return type;
    }

    public void setType(AnnonceType type) {
        this.type = type;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public Double getSurface() {
        return surface;
    }

    public void setSurface(Double surface) {
        this.surface = surface;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public AnnonceStatus getStatus() {
        return status;
    }

    public void setStatus(AnnonceStatus status) {
        this.status = status;
    }

    public List<String> getPhotos() {
        return photos;
    }

    public void setPhotos(List<String> photos) {
        this.photos = photos;
    }

    public Map<String, Object> getMeta() {
        return meta;
    }

    public void setMeta(Map<String, Object> meta) {
        this.meta = meta;
    }

    public Map<String, Object> getRulesJson() {
        return rulesJson;
    }

    public void setRulesJson(Map<String, Object> rulesJson) {
        this.rulesJson = rulesJson;
    }

    public Integer getRooms() {
        return rooms;
    }

    public void setRooms(Integer rooms) {
        this.rooms = rooms;
    }

    public Integer getBedrooms() {
        return bedrooms;
    }

    public void setBedrooms(Integer bedrooms) {
        this.bedrooms = bedrooms;
    }

    public Integer getBathrooms() {
        return bathrooms;
    }

    public void setBathrooms(Integer bathrooms) {
        this.bathrooms = bathrooms;
    }

    public Integer getFloor() {
        return floor;
    }

    public void setFloor(Integer floor) {
        this.floor = floor;
    }

    public Integer getTotalFloors() {
        return totalFloors;
    }

    public void setTotalFloors(Integer totalFloors) {
        this.totalFloors = totalFloors;
    }

    public Integer getYearBuilt() {
        return yearBuilt;
    }

    public void setYearBuilt(Integer yearBuilt) {
        this.yearBuilt = yearBuilt;
    }

    public Boolean getFurnished() {
        return furnished;
    }

    public void setFurnished(Boolean furnished) {
        this.furnished = furnished;
    }

    public String getPropertyCondition() {
        return propertyCondition;
    }

    public void setPropertyCondition(String propertyCondition) {
        this.propertyCondition = propertyCondition;
    }

    public Double getLandSurface() {
        return landSurface;
    }

    public void setLandSurface(Double landSurface) {
        this.landSurface = landSurface;
    }

    public List<String> getFeatures() {
        return features;
    }

    public void setFeatures(List<String> features) {
        this.features = features;
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }

    public String getLocationPrecision() {
        return locationPrecision;
    }

    public void setLocationPrecision(String locationPrecision) {
        this.locationPrecision = locationPrecision;
    }

    public String getDistrict() {
        return district;
    }

    public void setDistrict(String district) {
        this.district = district;
    }

    public Boolean getClearLocation() {
        return clearLocation;
    }

    public void setClearLocation(Boolean clearLocation) {
        this.clearLocation = clearLocation;
    }

    public String getVideoUrl() {
        return videoUrl;
    }

    public void setVideoUrl(String videoUrl) {
        this.videoUrl = videoUrl;
    }

    public String getVirtualTourUrl() {
        return virtualTourUrl;
    }

    public void setVirtualTourUrl(String virtualTourUrl) {
        this.virtualTourUrl = virtualTourUrl;
    }

    public java.util.List<String> getClearFields() {
        return clearFields;
    }

    public void setClearFields(java.util.List<String> clearFields) {
        this.clearFields = clearFields;
    }
}
