package com.phubv.oneboard.data.online

import com.phubv.oneboard.domain.model.RadioStation

/** One Jamendo result as the live API returned it on 2026-11-12 (values shortened, the client_id left out of `next`). */
internal const val JAMENDO_SAMPLE = """
{"headers":{"status":"success","code":0,"error_message":"","warnings":"","results_count":2,
 "next":"https://api.jamendo.com/v3.0/tracks?format=json&offset=20"},
 "results":[
 {"id":"1347774","name":"Etude in G Major","duration":194,"artist_id":"1","artist_name":"Alexander Morozov",
  "artist_idstr":"x","album_name":"Etudes","album_id":"159026","license_ccurl":"http://creativecommons.org/licenses/by-nc-nd/3.0/",
  "position":1,"releasedate":"2017-01-01","album_image":"https://usercontent.jamendo.com?type=album&id=159026&width=300",
  "audio":"https://prod-1.storage.jamendo.com/?trackid=1347774&format=mp32&from=abc",
  "audiodownload":"https://prod-1.storage.jamendo.com/download/track/1347774/mp32/",
  "prourl":"","shorturl":"https://jamen.do/t/1347774","shareurl":"https://www.jamendo.com/track/1347774",
  "waveform":"{}","image":"https://usercontent.jamendo.com?type=album&id=159026&width=300&trackid=1347774",
  "audiodownload_allowed":true,"content_id_free":false},
 {"id":"2","name":"No audio","duration":10,"artist_name":"Nobody","audio":"","image":"","shareurl":"https://www.jamendo.com/track/2"}
 ]}
"""

/** Shape of a Radio Browser station (live response of 2026-11-12), plus two bad ones. */
internal const val STATIONS_SAMPLE = """
[{"changeuuid":"c","stationuuid":"d1a54d2e-623e-4970-ab11-35f7b56c5ec3","name":"Classic Vinyl HD ",
  "url":"https://icecast.walmradio.com:8443/classic","url_resolved":"https://icecast.walmradio.com:8443/classic",
  "homepage":"https://walmradio.com","favicon":"https://icecast.walmradio.com:8443/classic.jpg",
  "tags":"1930,1940,jazz,big band","country":"The United States","countrycode":"US","state":"","language":"english",
  "votes":1,"codec":"MP3","bitrate":320,"hls":0,"lastcheckok":1,"clickcount":10,"geo_lat":null,"geo_long":null,"ssl_error":0},
 {"stationuuid":"bad","name":"Broken","url_resolved":"https://x.example/s","codec":"MP3","bitrate":64,"hls":0,"lastcheckok":0}]
"""

internal fun station(
    uuid: String = "uuid-1",
    name: String = "Jazz FM",
    countryCode: String? = "GB",
    codec: String = "MP3",
    bitrate: Int = 128,
) = RadioStation(
    uuid = uuid,
    name = name,
    streamUrl = "https://stream.example/$uuid",
    iconUrl = null,
    countryCode = countryCode,
    codec = codec,
    bitrateKbps = bitrate,
    tags = listOf("jazz"),
)
