<template>
  <div
    id="map"
    ref="mapScroller"
    :style="{
      height: '100%',
      width: '100%',
      margin: 0,
      display: 'flex',
      flexDirection: 'column',
      backgroundColor: 'white',
      overflow: 'hidden',
      maxWidth: '100%',
      boxSizing: 'border-box',
    }"
  >
    <!-- Progress modal (similar to web-add in list.vue)-->
    <div
      id="mapWorkingModal"
      v-if="mapWorking"
      @click.stop
      style="
        position: fixed;
        top: 50%;
        left: 50%;
        transform: translate(-50%, -50%);
        background-color: white;
        padding: 30px 40px;
        border: 2px solid black;
        border-radius: 10px;
        box-shadow: 0 4px 6px rgba(0, 0, 0, 0.3);
        z-index: 1000;
        text-align: center;
      "
    >
      <div style="font-size: 18px; font-weight: bold; margin-bottom: 10px">
        {{ mapWorkingTitle }}
      </div>
      <div style="font-size: 20px; color: #0066cc; margin-bottom: 15px">
        {{ mapWorkingShowName }}
      </div>
      <div style="font-size: 18px; color: #666; margin-bottom: 6px">
        {{ mapWorkingStatus || "Please wait ..." }}
      </div>
    </div>
    <div
      id="maperr"
      v-if="mapError &amp;&amp; Object.keys(seriesMap).length === 0"
      style="
        display: flex;
        align-items: center;
        justify-content: center;
        height: 100%;
        width: 100%;
        font-size: 20px;
        font-weight: bold;
        color: red;
        text-align: center;
        padding: 20px;
      "
    >
      {{ mapError }}
    </div>
    <div
      id="maphdr"
      v-else
      style="
        position: sticky;
        top: 0px;
        z-index: 50;
        background-color: white;
        padding-bottom: 5px;
      "
    >
      <div
        id="maphdr1"
        style="
          margin: 0 5px;
          display: flex;
          justify-content: space-between;
          align-items: center;
        "
      >
        <div
          id="mapshow"
          class="pane-header-title"
          :style="{
            marginLeft: '15px',
          }"
        >
          {{ mapShow?.name
          }}{{
            selectedEpisode ? " " + formatSelectedEpisode(selectedEpisode) : ""
          }}
        </div>
        <div style="display: flex">
          <div
            id="mapbuttons"
            v-if="!simpleMode"
            style="display: flex; gap: 5px; flex-shrink: 0"
          >
            <button
              @click.stop.prevent="noop"
              @pointerdown.stop.prevent="startArrowPan($event, -1)"
              @pointerup.stop.prevent="stopArrowPan"
              @pointercancel.stop.prevent="stopArrowPan"
              @lostpointercapture.stop.prevent="stopArrowPan"
              :disabled="!canPanLeft"
              :style="{
                opacity: canPanLeft ? 1 : 0.35,
                cursor: canPanLeft ? 'pointer' : 'default',
              }"
              style="
                font-size: 13.5px;
                margin: 4.5px;
                max-height: 21.5px;
                border-radius: 7px;
              "
            >
              ←
            </button>
            <button
              @click.stop.prevent="noop"
              @pointerdown.stop.prevent="startArrowPan($event, 1)"
              @pointerup.stop.prevent="stopArrowPan"
              @pointercancel.stop.prevent="stopArrowPan"
              @lostpointercapture.stop.prevent="stopArrowPan"
              :disabled="!canPanRight"
              :style="{
                opacity: canPanRight ? 1 : 0.35,
                cursor: canPanRight ? 'pointer' : 'default',
              }"
              style="
                font-size: 13.5px;
                margin: 4.5px;
                max-height: 21.5px;
                border-radius: 7px;
              "
            >
              →
            </button>
            <button
              @click.stop="toggleEpisodePane"
              :disabled="!hasSelectedCell"
              :style="{
                '--btn-bg': showEpisodePane ? 'lightgray' : 'whitesmoke',
                opacity: hasSelectedCell ? 1 : 0.35,
                cursor: hasSelectedCell ? 'pointer' : 'default',
              }"
              style="
                font-size: 13.5px;
                cursor: pointer;
                margin: 4.5px 0 4.5px 4.5px;
                max-height: 21.5px;
                border-radius: 7px;
              "
            >
              Episode
            </button>
            <button
              @click.stop="toggleExtrasPane"
              :disabled="extrasRows.length === 0"
              :style="{
                '--btn-bg': extrasOpen ? 'lightgray' : 'whitesmoke',
                opacity: extrasRows.length > 0 ? 1 : 0.35,
                cursor: extrasRows.length > 0 ? 'pointer' : 'default',
              }"
              style="
                font-size: 13.5px;
                cursor: pointer;
                margin: 4.5px 0 4.5px 4.5px;
                max-height: 21.5px;
                border-radius: 7px;
              "
            >
              Extras
            </button>
            <button
              v-if="mapShow?.inLibrary !== false"
              @click.stop="handleSelectedPlay"
              :disabled="!selectedPlayPath"
              :style="{
                opacity: selectedPlayPath ? 1 : 0.35,
                cursor: selectedPlayPath ? 'pointer' : 'default',
              }"
              style="
                font-size: 13.5px;
                cursor: pointer;
                margin: 4.5px 0 4.5px 4.5px;
                max-height: 21.5px;
                border-radius: 7px;
              "
            >
              Play
            </button>
            <button
              v-if="mapShow?.inLibrary !== false"
              @click.stop="handleSelectedTv"
              :disabled="!firstSelectedEpisode"
              :style="{
                opacity: firstSelectedEpisode ? 1 : 0.35,
                cursor: firstSelectedEpisode ? 'pointer' : 'default',
              }"
              style="
                font-size: 13.5px;
                cursor: pointer;
                margin: 4.5px 0 4.5px 4.5px;
                max-height: 21.5px;
                border-radius: 7px;
              "
            >
              TV
            </button>
          </div>
          <div
            v-if="simpleMode"
            style="display: flex; gap: 5px; flex-shrink: 0"
          >
            <button
              @click.stop="toggleEpisodePane"
              :disabled="!hasSelectedCell"
              :style="{
                '--btn-bg': showEpisodePane ? 'lightgray' : 'whitesmoke',
                opacity: hasSelectedCell ? 1 : 0.35,
                cursor: hasSelectedCell ? 'pointer' : 'default',
              }"
              style="
                font-size: 13.5px;
                cursor: pointer;
                margin: 4.5px 0 4.5px 4.5px;
                max-height: 21.5px;
                border-radius: 7px;
              "
            >
              Episode
            </button>
            <button
              @click.stop="toggleExtrasPane"
              :disabled="extrasRows.length === 0"
              :style="{
                '--btn-bg': extrasOpen ? 'lightgray' : 'whitesmoke',
                opacity: extrasRows.length > 0 ? 1 : 0.35,
                cursor: extrasRows.length > 0 ? 'pointer' : 'default',
              }"
              style="
                font-size: 13.5px;
                cursor: pointer;
                margin: 4.5px 0 4.5px 4.5px;
                max-height: 21.5px;
                border-radius: 7px;
              "
            >
              Extras
            </button>
            <button
              v-if="mapShow?.inLibrary !== false"
              @click.stop="handleSelectedPlay"
              :disabled="!selectedPlayPath"
              :style="{
                opacity: selectedPlayPath ? 1 : 0.35,
                cursor: selectedPlayPath ? 'pointer' : 'default',
              }"
              style="
                font-size: 13.5px;
                cursor: pointer;
                margin: 4.5px 0 4.5px 4.5px;
                max-height: 21.5px;
                border-radius: 7px;
              "
            >
              Play
            </button>
            <button
              v-if="mapShow?.inLibrary !== false"
              @click.stop="handleSelectedTv"
              :disabled="!firstSelectedEpisode"
              :style="{
                opacity: firstSelectedEpisode ? 1 : 0.35,
                cursor: firstSelectedEpisode ? 'pointer' : 'default',
              }"
              style="
                font-size: 13.5px;
                cursor: pointer;
                margin: 4.5px 0 4.5px 4.5px;
                max-height: 21.5px;
                border-radius: 7px;
              "
            >
              TV
            </button>
          </div>
        </div>
      </div>
      <div
        id="maphdr2"
        style="
          display: flex;
          justify-content: space-between;
          align-items: center;
          margin: 0 10px 5px 10px;
          font-size: 15px;
        "
      >
        <div
          style="
            display: flex;
            flex-wrap: wrap;
            align-items: center;
            color: red;
            padding-left: 5px;
          "
        >
          <span
            v-for="(part, idx) in hdr2Parts"
            :key="idx"
            style="white-space: nowrap"
            ><span
              v-if="idx &gt; 0"
              style="padding: 0 6px; font-weight: bold"
              >|</span
            ><span>{{ part }}</span></span
          ><span
            v-if="mapShow?.inLibrary === false"
            style="white-space: nowrap"
            ><span
              v-if="hdr2Parts &amp;&amp; hdr2Parts.length &gt; 0"
              style="padding: 0 6px; font-weight: bold"
              >|</span
            ><span
              @click.stop.prevent="handleNotInLibraryClick($event)"
              style="font-weight: bold; cursor: pointer; white-space: nowrap"
              >Not In Library</span
            ></span
          >
        </div>
        <div
          v-if="!simpleMode"
          style="display: flex; flex-shrink: 0; align-items: center"
        >
          <button
            v-if="firstSelectedPosMs > 0"
            @click.stop="handleClearPositions"
            :style="{ '--btn-bg': posFlash ? 'lightgray' : 'whitesmoke' }"
            style="
              font-size: 13.5px;
              cursor: pointer;
              margin: 4.5px 4.5px 4.5px 0;
              max-height: 21.5px;
              border-radius: 7px;
              white-space: nowrap;
              font-weight: bold;
              color: red;
            "
          >
            Pos: {{ firstSelectedPosStr }}
          </button>
          <button
            @click.stop="handleSelectedWatch"
            :disabled="!hasMapSelection"
            :style="{
              opacity: hasMapSelection ? 1 : 0.35,
              cursor: hasMapSelection ? 'pointer' : 'default',
            }"
            style="
              font-size: 13.5px;
              cursor: pointer;
              margin: 4.5px 0 4.5px 4.5px;
              max-height: 21.5px;
              border-radius: 7px;
            "
          >
            Watched
          </button>
          <button
            @click.stop="handleMapIntroClick"
            :disabled="!introCellPath"
            :style="{
              opacity: introCellPath ? 1 : 0.35,
              cursor: introCellPath ? 'pointer' : 'default',
            }"
            style="
              font-size: 13.5px;
              cursor: pointer;
              margin: 4.5px 0 4.5px 4.5px;
              max-height: 21.5px;
              border-radius: 7px;
            "
          >
            Intro
          </button>
          <button
            @click.stop="onGapchkClick"
            :disabled="!mapShow?.id"
            :style="{
              '--btn-bg': gapchkFlash ? 'lightgray' : 'whitesmoke',
              opacity: mapShow?.id ? 1 : 0.35,
              cursor: mapShow?.id ? 'pointer' : 'default',
            }"
            style="
              font-size: 13.5px;
              cursor: pointer;
              margin: 4.5px 0 4.5px 4.5px;
              max-height: 21.5px;
              border-radius: 7px;
            "
          >
            Gapchk
          </button>
          <button
            @click.stop="onIgnoreGapsClick"
            :disabled="!canIgnoreGaps"
            :style="{
              '--btn-bg': ignoreGapsFlash ? 'lightgray' : 'whitesmoke',
              opacity: canIgnoreGaps ? 1 : 0.35,
              cursor: canIgnoreGaps ? 'pointer' : 'default',
            }"
            style="
              font-size: 13.5px;
              cursor: pointer;
              margin: 4.5px 0 4.5px 4.5px;
              max-height: 21.5px;
              border-radius: 7px;
            "
          >
            Ignore gaps
          </button>
          <button
            v-if="mapShow?.inLibrary !== false"
            @click.stop="onPruneClick"
            :disabled="!hasWatchedFile"
            :style="{
              '--btn-bg': pruneFlash ? 'lightgray' : 'whitesmoke',
              opacity: hasWatchedFile ? 1 : 0.35,
              cursor: hasWatchedFile ? 'pointer' : 'default',
            }"
            style="
              font-size: 13.5px;
              cursor: pointer;
              margin: 4.5px 0 4.5px 4.5px;
              max-height: 21.5px;
              border-radius: 7px;
            "
          >
            Prune
          </button>
          <button
            @click.stop="handleMapTorClick"
            :disabled="!hasSelectedCell"
            :style="{
              opacity: hasSelectedCell ? 1 : 0.35,
              cursor: hasSelectedCell ? 'pointer' : 'default',
            }"
            style="
              font-size: 13.5px;
              cursor: pointer;
              margin: 4.5px 0 4.5px 4.5px;
              max-height: 21.5px;
              border-radius: 7px;
            "
          >
            Tor
          </button>
          <button
            @click.stop="handleSelectedDelete"
            :disabled="!hasMapSelection"
            :style="{
              opacity: hasMapSelection ? 1 : 0.35,
              cursor: hasMapSelection ? 'pointer' : 'default',
            }"
            style="
              font-size: 13.5px;
              cursor: pointer;
              margin: 4.5px 0 4.5px 4.5px;
              max-height: 21.5px;
              border-radius: 7px;
            "
          >
            Del
          </button>
        </div>
      </div>
    </div>
    <div
      v-if="!hideMapBottom"
      style="
        flex: 1 1 auto;
        min-height: 0px;
        margin-left: 15px;
        margin-right: 15px;
        box-sizing: border-box;
        display: flex;
        flex-direction: row;
        gap: 30px;
      "
    >
      <div
        id="maptable"
        style="
          flex: 1 1 auto;
          min-height: 0px;
          box-sizing: border-box;
          position: relative;
          overflow: hidden;
        "
      >
        <!-- No scrollbars: pan the table with arrows (horizontal) and mouse wheel (vertical).-->
        <div
          id="maptblpane"
          ref="mapViewport"
          @selectstart.prevent
          @wheel.stop.prevent="handleMapWheel"
          @pointerdown="handleMapPointerDown"
          @pointermove="handleMapPointerMove"
          @pointerup="handleMapPointerUp"
          @pointercancel="handleMapPointerUp"
          style="
            position: absolute;
            inset: 0;
            overflow: hidden;
            box-sizing: border-box;
            touch-action: none;
            user-select: none;
          "
        >
          <!-- Sticky header row: moves horizontally with pan but stays fixed vertically.-->
          <div
            ref="mapHeader"
            style="
              position: absolute;
              left: 0;
              right: 0;
              top: 0;
              overflow: hidden;
              box-sizing: border-box;
              background-color: white;
            "
          >
            <table
              :style="{
                fontSize: '16px',
                borderCollapse: 'collapse',
                transform: 'translate(' + -mapScrollLeft + 'px,0px)',
              }"
            >
              <tbody>
                <tr style="font-weight: bold">
                  <td
                    :style="{
                      width: '30px',
                      minWidth: '30px',
                      maxWidth: '30px',
                      height: '22px',
                      minHeight: '22px',
                      maxHeight: '22px',
                      lineHeight: '16px',
                      whiteSpace: 'nowrap',
                      verticalAlign: 'middle',
                      textAlign: 'center',
                      padding: '1px 4px',
                      border: '1px solid #ccc',
                      backgroundColor: 'white',
                    }"
                  >
                    &nbsp;
                  </td>
                  <td
                    v-for="season in seriesMapSeasons"
                    @mousedown.prevent
                    @click.alt.exact="handleSeasonAltClick($event, season)"
                    @click.exact="handleSeasonPlainClick($event, season)"
                    @click.ctrl="handleSeasonClick($event, season)"
                    :style="{
                      width: '30px',
                      minWidth: '30px',
                      maxWidth: '30px',
                      height: '22px',
                      minHeight: '22px',
                      maxHeight: '22px',
                      lineHeight: '16px',
                      whiteSpace: 'nowrap',
                      verticalAlign: 'middle',
                      padding: '1px 4px',
                      textAlign: 'center',
                      border: '1px solid #ccc',
                      backgroundColor:
                        copiedSeason === season
                          ? '#ffcccc'
                          : selectedSeasons.has(season)
                            ? 'lightgreen'
                            : 'white',
                      cursor: simpleMode ? 'default' : 'pointer',
                    }"
                    :key="season"
                  >
                    S{{ season }}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <!-- Sticky top-left corner cell (covers the moving blank header cell when panning horizontally).-->
          <div
            style="
              position: absolute;
              left: 0;
              top: 0;
              z-index: 6;
              overflow: hidden;
              background-color: white;
              pointer-events: none;
            "
          >
            <table :style="{ fontSize: '16px', borderCollapse: 'collapse' }">
              <tbody>
                <tr style="font-weight: bold">
                  <td
                    :style="{
                      width: '30px',
                      minWidth: '30px',
                      maxWidth: '30px',
                      height: '22px',
                      minHeight: '22px',
                      maxHeight: '22px',
                      lineHeight: '16px',
                      whiteSpace: 'nowrap',
                      verticalAlign: 'middle',
                      textAlign: 'center',
                      padding: '1px 4px',
                      border: '1px solid #ccc',
                      backgroundColor: 'white',
                    }"
                  >
                    &nbsp;
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <!-- Body viewport starts below the sticky header.-->
          <div
            ref="mapBodyViewport"
            :key="'map-body-' + mapUpdateKey"
            :style="{
              position: 'absolute',
              left: '0',
              right: '0',
              top: mapHeaderH + 'px',
              bottom: '0',
              overflow: 'hidden',
              boxSizing: 'border-box',
            }"
          >
            <table
              ref="mapBodyTable"
              :style="{
                fontSize: '16px',
                borderCollapse: 'collapse',
                transform:
                  'translate(' + -mapScrollLeft + 'px,' + -mapScrollTop + 'px)',
              }"
            >
              <tbody>
                <tr
                  v-for="episode in seriesMapEpis"
                  :key="mapUpdateKey + '-ep-' + episode"
                  style="outline: thin solid"
                >
                  <td
                    :style="{
                      fontWeight: 'bold',
                      width: '30px',
                      minWidth: '30px',
                      maxWidth: '30px',
                      height: '22px',
                      minHeight: '22px',
                      maxHeight: '22px',
                      lineHeight: '16px',
                      whiteSpace: 'nowrap',
                      verticalAlign: 'middle',
                      textAlign: 'center',
                      padding: '1px 4px',
                      border: '1px solid #ccc',
                      backgroundColor: 'white',
                    }"
                  >
                    {{ episode }}
                  </td>
                  <td
                    v-for="season in seriesMapSeasons"
                    :key="mapUpdateKey + '-' + season + '.' + episode"
                    @mousedown.prevent
                    @click.alt.exact="
                      handleEpisodeAltClick($event, mapShow, season, episode)
                    "
                    @click.exact="
                      handleEpisodePlainClick($event, mapShow, season, episode)
                    "
                    @click.ctrl="
                      handleEpisodeClick($event, mapShow, season, episode)
                    "
                    @click.shift="
                      handleEpisodeClick($event, mapShow, season, episode)
                    "
                    @click.ctrl.shift="
                      handleEpisodeClick($event, mapShow, season, episode)
                    "
                    :style="{
                      cursor: 'pointer',
                      width: '30px',
                      minWidth: '30px',
                      maxWidth: '30px',
                      height: '22px',
                      minHeight: '22px',
                      maxHeight: '22px',
                      lineHeight: '16px',
                      whiteSpace: 'nowrap',
                      verticalAlign: 'middle',
                      padding: '1px 4px',
                      textAlign: 'center',
                      border: '1px solid #ccc',
                      backgroundColor:
                        copiedCellKey === cellKey(season, episode)
                          ? '#ffcccc'
                          : selectedCells.has(cellKey(season, episode))
                            ? 'lightgreen'
                            : seriesMap[season]?.[episode]?.error
                              ? 'yellow'
                              : seriesMap[season]?.[episode]?.noFile
                                ? '#faa'
                                : 'white',
                      boxShadow:
                        [
                          storyMarks.bottom.has(cellKey(season, episode)) &&
                            'inset 0 -3px 0 red',
                          storyMarks.top.has(cellKey(season, episode)) &&
                            'inset 0 3px 0 red',
                        ]
                          .filter(Boolean)
                          .join(', ') || 'none',
                    }"
                  >
                    <span
                      v-if="ignoredGapSet.has(cellKey(season, episode))"
                      title="gap ignored"
                      >i</span
                    ><span v-if="seriesMap?.[season]?.[episode]?.pos > 0">p</span
                    ><span v-if="seriesMap?.[season]?.[episode]?.played">
                      w</span
                    ><span
                      v-if="
                        seriesMap?.[season]?.[episode]?.avail &&
                        !seriesMap?.[season]?.[episode]?.unaired &&
                        mapShow?.inLibrary !== false
                      "
                    >
                      {{
                        qualityChar(seriesMap[season][episode].quality)
                      }}</span
                    ><span
                      v-if="seriesMap?.[season]?.[episode]?.noFile &amp;&amp; !seriesMap?.[season]?.[episode]?.unaired"
                    >
                      -</span
                    ><span
                      v-if="seriesMap?.[season]?.[episode]?.unaired &amp;&amp; !seriesMap?.[season]?.[episode]?.played &amp;&amp; seriesMap?.[season]?.[episode]?.noFile"
                      >u</span
                    >
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <!-- Sticky season column (covers the moving season cells when panning horizontally).-->
          <div
            @pointerdown="handleMapPointerDown"
            @pointermove="handleMapPointerMove"
            @pointerup="handleMapPointerUp"
            @pointercancel="handleMapPointerUp"
            :style="{
              position: 'absolute',
              left: '0',
              top: mapHeaderH + 'px',
              bottom: '0',
              width: '30px',
              overflow: 'hidden',
              zIndex: 5,
              backgroundColor: 'white',
              pointerEvents: 'auto',
              touchAction: 'none',
            }"
          >
            <table
              :style="{
                fontSize: '16px',
                borderCollapse: 'collapse',
                transform: 'translate(0px,' + -mapScrollTop + 'px)',
              }"
            >
              <tbody>
                <tr
                  v-for="episode in seriesMapEpis"
                  :key="mapUpdateKey + '-sticky-ep-' + episode"
                  style="outline: thin solid"
                >
                  <td
                    :style="{
                      fontWeight: 'bold',
                      width: '30px',
                      minWidth: '30px',
                      maxWidth: '30px',
                      height: '22px',
                      minHeight: '22px',
                      maxHeight: '22px',
                      lineHeight: '16px',
                      whiteSpace: 'nowrap',
                      verticalAlign: 'middle',
                      textAlign: 'center',
                      padding: '1px 4px',
                      border: '1px solid #ccc',
                      backgroundColor: 'white',
                    }"
                  >
                    {{ episode }}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
      <!-- Season dates table -->
      <div style="flex: 0 0 auto; overflow-y: auto; overflow-x: hidden">
        <table
          style="
            font-size: 16px;
            border-collapse: collapse;
            white-space: nowrap;
          "
        >
          <thead>
            <tr style="font-weight: bold">
              <th
                style="
                  padding: 1px 4px;
                  border: 1px solid #ccc;
                  text-align: center;
                  background-color: white;
                  height: 22px;
                  line-height: 16px;
                  vertical-align: middle;
                "
              ></th>
              <th
                style="
                  padding: 1px 4px;
                  border: 1px solid #ccc;
                  text-align: center;
                  background-color: white;
                  height: 22px;
                  line-height: 16px;
                  vertical-align: middle;
                "
              >
                Start
              </th>
              <th
                style="
                  padding: 1px 4px;
                  border: 1px solid #ccc;
                  text-align: center;
                  background-color: white;
                  height: 22px;
                  line-height: 16px;
                  vertical-align: middle;
                "
              >
                End
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="season in seriesMapSeasons"
              :key="'dates-' + season"
              style="outline: thin solid"
            >
              <td
                style="
                  font-weight: bold;
                  padding: 1px 4px;
                  border: 1px solid #ccc;
                  text-align: center;
                  height: 22px;
                  line-height: 16px;
                  vertical-align: middle;
                "
              >
                S{{ season }}
              </td>
              <td
                style="
                  padding: 4px 10px;
                  border: 1px solid #ccc;
                  text-align: center;
                  height: 22px;
                  line-height: 16px;
                  vertical-align: middle;
                "
              >
                {{ seasonDateRanges[season]?.start || "" }}
              </td>
              <td
                style="
                  padding: 4px 10px;
                  border: 1px solid #ccc;
                  text-align: center;
                  height: 22px;
                  line-height: 16px;
                  vertical-align: middle;
                "
              >
                {{ seasonDateRanges[season]?.end || "" }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
    <div
      v-if="
        !hideMapBottom &&
        showEpisodePane &&
        mapImageExpanded &&
        episodeInfo?.image
      "
      @click="mapImageExpanded = false"
      style="border-top: 6px solid black; cursor: pointer"
    >
      <img
        :src="episodeInfo.image"
        alt="episode"
        style="
          display: block;
          width: 100%;
          aspect-ratio: 16 / 9;
          object-fit: cover;
        "
      />
    </div>
    <div
      v-if="!hideMapBottom && showEpisodePane && selectedEpisode && episodeInfo"
      style="
        border-top: 3px solid black;
        flex: 0 0 auto;
        max-height: min(320px, 45vh);
        overflow: hidden;
      "
    >
      <div
        style="
          display: grid;
          grid-template-columns: minmax(220px, 1fr) 1fr;
          gap: 0;
          padding: 7px 0;
          align-items: stretch;
          height: min(320px, 45vh);
          min-height: 150px;
          overflow: hidden;
        "
      >
        <button
          v-if="episodeInfo.image"
          @click.stop="mapImageExpanded = !mapImageExpanded"
          style="
            padding: 0;
            margin: 0;
            border: 0;
            background: transparent;
            cursor: pointer;
            height: 100%;
            overflow: hidden;
          "
        >
          <img
            :src="episodeInfo.image"
            alt="episode"
            style="
              display: block;
              width: 100%;
              height: 100%;
              aspect-ratio: 16 / 9;
              object-fit: cover;
            "
          />
        </button>
        <div
          v-else
          style="
            width: 100%;
            height: 100%;
            min-height: 140px;
            background-color: #ddd;
            aspect-ratio: 16 / 9;
          "
        ></div>
        <div
          style="
            padding: 4px 8px;
            min-height: 0;
            overflow-y: auto;
            color: #333;
            font-size: 16px;
            line-height: 22px;
          "
        >
          <div
            v-if="selectedEpisodeAired || episodeInfo.runtime"
            style="
              display: flex;
              justify-content: space-between;
              align-items: baseline;
              gap: 8px;
              font-weight: bold;
            "
          >
            <span>{{ selectedEpisodeAired }}</span>
            <span v-if="episodeInfo.runtime">
              {{ episodeInfo.runtime }} mins
            </span>
          </div>
          <div v-if="selectedEpisodeBelongs" style="font-style: italic">
            {{ selectedEpisodeBelongs }}
          </div>
          <table
            v-if="specialFacts.length > 0"
            style="border-collapse: collapse; margin: 4px 0"
          >
            <tbody>
              <tr v-for="[label, value] in specialFacts" :key="label">
                <td
                  style="
                    padding: 0 10px 0 0;
                    white-space: nowrap;
                    vertical-align: top;
                    font-weight: bold;
                  "
                >
                  {{ label }}
                </td>
                <td style="padding: 0; word-break: break-word">{{ value }}</td>
              </tr>
            </tbody>
          </table>
          <div v-if="episodeInfo.overview">
            {{ episodeInfo.overview }}
          </div>
        </div>
      </div>
    </div>

    <!-- The extras pane: TVDB's season 0 entries that are not counted
         specials: featurettes, podcasts, interviews and the like. For reading
         only -- nothing in the table can be selected or acted on. It takes the
         episode pane's place; the Extras button toggles it, and it is closed
         when a show opens. -->
    <div
      v-if="!hideMapBottom && extrasOpen && extrasRows.length > 0"
      style="
        border-top: 3px solid black;
        flex: 0 0 auto;
        height: min(320px, 45vh);
        overflow-y: auto;
      "
    >
      <div>
        <table
          style="
            width: 100%;
            font-size: 16.8px;
            border-collapse: collapse;
            color: black;
            user-select: none;
          "
        >
          <thead>
            <tr>
              <th
                v-for="heading in [
                  'Epi',
                  'Aired',
                  'Title',
                  'Category',
                  'Mins',
                  'Belongs',
                ]"
                :key="heading"
                style="
                  padding: 2px 6px;
                  border: 1px solid black;
                  text-align: left;
                  background-color: white;
                  position: sticky;
                  top: 0;
                "
              >
                {{ heading }}
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in extrasRows" :key="row.key">
              <td style="padding: 2px 6px; border: 1px solid black; white-space: nowrap; text-align: right">
                {{ row.episode }}
              </td>
              <td style="padding: 2px 6px; border: 1px solid black; white-space: nowrap">
                {{ row.aired }}
              </td>
              <td style="padding: 2px 6px; border: 1px solid black">
                {{ row.title }}
              </td>
              <td style="padding: 2px 6px; border: 1px solid black; white-space: nowrap">
                {{ row.category }}
              </td>
              <td style="padding: 2px 6px; border: 1px solid black; white-space: nowrap; text-align: right">
                {{ row.runtime }}
              </td>
              <td style="padding: 2px 6px; border: 1px solid black; white-space: nowrap">
                {{ row.belongs }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- Gapchk confirmation: the complete list of what the button would do.
         Two of the steps move files, so nothing runs until this is accepted. -->
    <div
      v-if="gapchkConfirmShow"
      @click.self="gapchkConfirmShow = null"
      style="
        position: fixed;
        inset: 0;
        background: rgba(0, 0, 0, 0.45);
        display: flex;
        align-items: center;
        justify-content: center;
        z-index: 9999;
      "
    >
      <div
        style="
          background: white;
          color: black;
          border-radius: 9px;
          padding: 14px 18px;
          max-width: 720px;
          max-height: 74vh;
          overflow: auto;
          box-shadow: 0 6px 28px rgba(0, 0, 0, 0.4);
        "
      >
        <div style="font-weight: bold; font-size: 18px; margin-bottom: 8px">
          Gapchk — {{ gapchkConfirmShow }}
        </div>
        <div
          v-for="(a, i) in gapchkActions"
          :key="i"
          style="margin-bottom: 10px; font-size: 18px"
        >
          <div
            :style="{
              fontWeight: 'bold',
              color:
                a.kind === 'quarantine' || a.kind === 'merge' ? '#b00' : '#333',
            }"
          >
            {{
              a.kind === "quarantine" || a.kind === "merge"
                ? "WILL CHANGE FILES: "
                : ""
            }}{{ a.title }}
          </div>
          <div
            v-if="a.detail"
            style="color: #555; margin-left: 10px"
          >
            {{ a.detail }}
          </div>
          <div
            v-for="(it, j) in a.items"
            :key="j"
            style="margin-left: 20px; font-family: monospace; font-size: 18px"
          >
            {{ it }}
          </div>
        </div>
        <div style="margin-top: 12px; text-align: right">
          <button
            @click="gapchkConfirmShow = null"
            style="
              font-size: 18px;
              margin-right: 8px;
              border-radius: 7px;
              padding: 3px 12px;
            "
          >
            Cancel
          </button>
          <button
            @click="ignoreGapsFromDialog"
            :disabled="gapchkStrays.length === 0"
            :style="{
              opacity: gapchkStrays.length ? 1 : 0.35,
              cursor: gapchkStrays.length ? 'pointer' : 'default',
            }"
            style="
              font-size: 18px;
              margin-right: 8px;
              border-radius: 7px;
              padding: 3px 12px;
            "
          >
            Ignore
          </button>
          <button
            @click="runGapchkActions"
            style="font-size: 18px; border-radius: 7px; padding: 3px 12px"
          >
            Do it
          </button>
        </div>
      </div>
    </div>
    <div
      v-if="gapchkResult"
      style="
        position: fixed;
        top: 50%;
        left: 50%;
        transform: translate(-50%, -50%);
        background-color: white;
        color: black;
        padding: 30px 40px;
        border: 2px solid black;
        border-radius: 10px;
        box-shadow: 0 4px 6px rgba(0, 0, 0, 0.3);
        font-size: 18px;
        z-index: 9999;
        text-align: center;
      "
    >
      {{ gapchkResult }}
    </div>
  </div>
</template>

<script>
import * as tvdb from "../tvdb.js";
import * as showData from "../showData.js";
import * as srvr from "../srvr.js";
import { config } from "../config.js";
import evtBus from "../evtBus.js";
import { fmtPos, resolutionDigit, unilog } from "@tv/share";
import { logHere } from "../log.js";
import * as epd from "@tv/share";
import { alertDialog, confirmDialog } from "../dialog.js";

const MAP_ARROW_PAN_PX_PER_SEC = 400;
const MAP_PAN_SMOOTH_TAU_SEC = 0.1;
// The extras table crops a longer TVDB category to this many characters.
const EXTRAS_CATEGORY_MAX = 20;
// TVDB Special Category values that make a season 0 entry count as an episode
// (tv-srvr's season0.js has the same list).
const SPECIAL_COUNTED_CATEGORIES = new Set(["Episodic Special", "Movies", "Pilots"]);

export default {
  name: "Map",
  components: {},

  props: {
    mapShow: {
      type: Object,
      default: null,
    },
    hideMapBottom: {
      type: Boolean,
      default: true,
    },
    seriesMapSeasons: {
      type: Array,
      default: () => [],
    },
    seriesMapEpis: {
      type: Array,
      default: () => [],
    },
    seriesMap: {
      type: Object,
      default: () => ({}),
    },
    // TVDB's season 0 entries that are not counted specials, for the extras
    // table at the bottom: [{ episode, aired, title, category, runtime,
    // belongs }].
    seriesExtras: {
      type: Array,
      default: () => [],
    },
    mapError: {
      type: String,
      default: "",
    },
    simpleMode: {
      type: Boolean,
      default: false,
    },
    sizing: {
      type: Object,
      default: () => ({}),
    },
  },

  data() {
    return {
      seasonStates: {}, // Track original state for each season
      tvdbData: null,
      extrasOpen: false,

      mapWorking: false,
      mapWorkingTitle: "",
      mapWorkingShowName: "",
      mapWorkingStatus: "",

      mapScrollLeft: 0,
      mapScrollTop: 0,
      mapDesiredLeft: 0,
      mapHeaderH: 0,
      mapMaxScrollLeft: 0,
      mapMaxScrollTop: 0,
      arrowPanActive: false,
      mapPanRafId: 0,
      mapPanLastTs: 0,
      arrowPanTargetLeft: 0,
      arrowPanDir: 0,
      mapTouchActive: false,
      mapTouchPointerId: -1,
      mapTouchLastX: 0,
      mapTouchLastY: 0,
      mapTouchMoved: false,
      mapTouchMovedDist: 0,
      mapTouchSuppressClickUntil: 0,
      mapUpdateKey: 0,
      pruneFlash: false,
      gapchkFlash: false,
      gapchkConfirmShow: null,
      gapchkActions: [],
      gapchkStrays: [],
      gapchkResult: "",
      ignoreGapsFlash: false,
      posFlash: false,
      selectedSeasons: new Set(),
      selectedCells: new Set(),
      copiedSeason: null,
      copiedCellKey: null,
      selectionSeason: null,
      lastSelectedCell: null,
      showEpisodePane: false,
      selectedEpisode: null,
      episodeInfo: null,
      mapImageExpanded: false,
      episodeInfoRequestId: 0,
    };
  },

  computed: {
    // The extras table's rows, as shown. Every extra is in season 0, so the
    // episode is just its number.
    extrasRows() {
      return this.seriesExtras.map((extra) => {
        const category = extra.category || "untagged";
        return {
          key: extra.episode,
          episode: extra.episode,
          aired: this.formatEpisodeAired(extra.aired) || "no date",
          title: this.displayEpisodeTitle(extra.title),
          category:
            category.length > EXTRAS_CATEGORY_MAX
              ? category.slice(0, EXTRAS_CATEGORY_MAX - 1) + "…"
              : category,
          runtime: extra.runtime || "",
          belongs: extra.belongs || "",
        };
      });
    },
    datesLine() {
      if (!this.tvdbData) return "";
      const { firstAired, lastAired, status } = this.tvdbData;
      return ` ${firstAired || ""} ${lastAired || ""} ${status || ""}`;
    },
    firstAiredVal() {
      return this.tvdbData?.firstAired || "";
    },
    lastAiredVal() {
      return this.tvdbData?.lastAired || "";
    },
    statusVal() {
      return this.tvdbData?.status || "";
    },

    selectedEpisodeAired() {
      if (!this.selectedEpisode) return "";
      const aired =
        this.episodeInfo?.aired ||
        epd.getAired(
          this.tvdbData?.episodeData,
          this.selectedEpisode.s,
          this.selectedEpisode.e,
        );
      return this.formatEpisodeAired(aired);
    },

    // Where a selected season 0 episode belongs among the regular episodes,
    // from tv-srvr's computed placements, and where that came from.
    // Everything the show record knows about a selected season 0 episode, as
    // [label, value] rows for its episode card. Season 0 holds only the
    // specials that count as episodes; the reason one counts comes first.
    specialFacts() {
      const sel = this.selectedEpisode;
      if (!sel || sel.s !== 0) return [];
      const ep = this.tvdbData?.episodeData?.[0]?.[sel.e - 1];
      if (!ep) return [];
      const why = [
        ep.file && "it has a file",
        ep.watched && "it is watched",
        ep.category &&
          SPECIAL_COUNTED_CATEGORIES.has(ep.category) &&
          `TVDB calls it ${ep.category}`,
        ep.critical && "TVDB calls it critical to the story",
      ].filter(Boolean);
      const tvdbPlace = ep.airsBeforeSeason
        ? `before S${String(ep.airsBeforeSeason).padStart(2, "0")}` +
          (ep.airsBeforeEpisode
            ? `E${String(ep.airsBeforeEpisode).padStart(2, "0")}`
            : "")
        : ep.airsAfterSeason
          ? `after S${String(ep.airsAfterSeason).padStart(2, "0")}`
          : "";
      const file = ep.file ? String(ep.file).split("//").pop() : "";
      return [
        ["Counts because", why.join(", ")],
        ["Title", this.displayEpisodeTitle(ep.title)],
        ["Aired", this.formatEpisodeAired(ep.aired) || "no date"],
        ["Runtime", ep.runtime ? `${ep.runtime} mins` : ""],
        ["TVDB category", ep.category || "untagged"],
        ["Critical to story", ep.critical ? "yes" : "no"],
        ["TVDB placement", tvdbPlace],
        ["File", file],
        ["Resolution", ep.res ? `${ep.res}p` : ""],
        ["Watched", ep.watched ? "yes" : "no"],
        ["Resume at", this.fmtPosMs(ep.pos)],
        ["Last played", ep.lastPlayed ? String(ep.lastPlayed).slice(0, 16) : ""],
        ["Times played", ep.playCount ? String(ep.playCount) : ""],
        ["TVDB id", ep.tvdbId ? String(ep.tvdbId) : ""],
      ].filter(([, value]) => value);
    },
    selectedEpisodeBelongs() {
      const sel = this.selectedEpisode;
      if (!sel || sel.s !== 0) return "";
      const place = this.tvdbData?.placements?.[sel.e];
      if (!place) return "";
      return place.belongs
        ? `Belongs ${place.belongs} (${place.source})`
        : `Has no place among the episodes (${place.source})`;
    },
    // The nearest regular cells on either side of each selected season 0
    // episode in story order, from tv-srvr's placements: the one before gets
    // a red line on its bottom, the one after on its top.
    storyMarks() {
      const bottom = new Set();
      const top = new Set();
      for (const key of this.selectedCells) {
        const { season, episode } = this.parseCellKey(key);
        if (season !== 0) continue;
        const place = this.tvdbData?.placements?.[episode];
        if (place?.prev)
          bottom.add(this.cellKey(place.prev.season, place.prev.episode));
        if (place?.next)
          top.add(this.cellKey(place.next.season, place.next.episode));
      }
      return { bottom, top };
    },

    hdr2Parts() {
      const parts = [];

      // Add aired date of first selected episode at the far left
      let selSeason = null;
      if (this.selectedCells.size > 0) {
        const firstKey = Array.from(this.selectedCells)[0];
        const { season, episode } = this.parseCellKey(firstKey);
        selSeason = season;
        const aired = epd.getAired(this.tvdbData?.episodeData, season, episode);
        if (aired) {
          parts.push(aired);
        }
      }

      const rt = this.tvdbData?.averageRuntime;
      if (rt) {
        const si = this.mapShow?.seasonIntros;
        const entry =
          si &&
          (selSeason > 0
            ? epd.getSeasonIntro(si, selSeason)
            : si[1] ??
              si[Object.keys(si).sort((a, b) => Number(a) - Number(b))[0]]);
        if (entry?.none === true) {
          parts.push(`${rt} mins | none`);
        } else {
          const trimStr = fmtPos(entry?.trimPos ?? null);
          const skipStr = fmtPos(entry?.skipDur ?? null);
          parts.push(`${rt} mins | ${trimStr} | ${skipStr}`);
        }
      }

      const status = this.statusVal;
      if (status) parts.push(status);

      if (this.mapShow?.watchGap) parts.push("Watch Gap");
      if (this.mapShow?.fileGap) parts.push("Missing File");
      if (this.mapShow?.resDrop) parts.push("Resolution Drop");
      if (this.mapShow?.stray) {
        const n = this.mapShow.strayCount || 1;
        const at = `S${this.mapShow.straySeason}E${this.mapShow.strayEpisode}`;
        parts.push(
          n > 1 ? `Stray Files (${n}) from ${at}` : `Stray File ${at}`,
        );
      } else if (this.mapShow?.strayNote) {
        // The files are gone -- moved out, deleted, or TVDB finally published
        // the air date -- but the note stays until it is explicitly cleared,
        // so a non-aired file is never silently forgotten.
        parts.push(`Stray: ${this.mapShow.strayNote}`);
      }
      if (this.mapShow?.waitStr?.length)
        parts.push("Waiting " + this.mapShow.waitStr);

      return parts;
    },

    seasonDateRanges() {
      const seasons = this.seriesMapSeasons;
      if (!seasons?.length) return {};
      const ed = this.tvdbData?.episodeData;
      const result = {};
      const firstSeason = Math.min(...seasons);
      const lastSeason = Math.max(...seasons);
      const hasEd =
        Array.isArray(ed) && ed.some((s) => Array.isArray(s) && s.length);
      if (hasEd) {
        for (const season of seasons) {
          const seasonArr = ed[season];
          const dates = [];
          if (Array.isArray(seasonArr)) {
            for (let i = 0; i < seasonArr.length; i++) {
              const a = epd.getAired(ed, season, i + 1);
              if (a) dates.push(a);
            }
          }
          dates.sort();
          if (dates.length > 0) {
            let endDate = dates[dates.length - 1];
            const lastAired = this.tvdbData?.lastAired?.replace(/\//g, "-");
            if (season === lastSeason && lastAired && lastAired > endDate) {
              endDate = lastAired;
            }
            result[season] = {
              start: dates[0].replace(/-/g, "/"),
              end: endDate.replace(/-/g, "/"),
            };
          }
        }
      } else {
        // No episode-level data — show series firstAired/lastAired on first/last season only
        const fa = this.tvdbData?.firstAired;
        const la = this.tvdbData?.lastAired;
        for (const season of seasons) {
          result[season] = {
            start: season === firstSeason && fa ? fa.replace(/-/g, "/") : "-",
            end: season === lastSeason && la ? la.replace(/-/g, "/") : "-",
          };
        }
      }
      return result;
    },

    canPanLeft() {
      const eps = 0.5;
      return (this.mapScrollLeft || 0) > eps;
    },

    canPanRight() {
      const eps = 0.5;
      return (this.mapScrollLeft || 0) < (this.mapMaxScrollLeft || 0) - eps;
    },

    hasMapSelection() {
      return this.selectedSeasons.size > 0 || this.selectedCells.size > 0;
    },
    // The show's ignoreGaps entries ("S2E2") as map cell keys ("2.2").
    ignoredGapSet() {
      const set = new Set();
      const list = Array.isArray(this.mapShow?.ignoreGaps)
        ? this.mapShow.ignoreGaps
        : [];
      for (const entry of list) {
        const m = /^S(\d+)E(\d+)$/.exec(String(entry));
        if (m) set.add(this.cellKey(Number(m[1]), Number(m[2])));
      }
      return set;
    },
    canIgnoreGaps() {
      return this.selectedCells.size > 0;
    },
    // The button toggles: if any selected episode is ignored, it un-ignores
    // them all; only when none are does it ignore them.
    ignoreGapsRemoves() {
      for (const key of this.selectedCells) {
        if (this.ignoredGapSet.has(key)) return true;
      }
      return false;
    },
    hasWatchedFile() {
      for (const season of this.seriesMapSeasons || []) {
        const seasonCells = this.seriesMap?.[season];
        if (!seasonCells) continue;
        for (const episode of Object.keys(seasonCells)) {
          const cell = seasonCells[episode];
          if (cell?.played && cell?.path && !cell?.noFile) return true;
        }
      }
      return false;
    },
    firstSelectedCellPath() {
      if (this.selectedCells.size === 0) return null;
      const firstKey = Array.from(this.selectedCells)[0];
      const { season, episode } = this.parseCellKey(firstKey);
      return this.seriesMap?.[season]?.[episode]?.path || null;
    },
    // The file intro marking would open for the selection: never a season 0
    // episode, whose opening may not match the show's intro.
    introCellPath() {
      if (this.selectedCells.size === 0) return null;
      const { season } = this.parseCellKey(Array.from(this.selectedCells)[0]);
      return season === 0 ? null : this.firstSelectedCellPath;
    },
    hasSelectedCell() {
      return this.selectedCells.size > 0;
    },
    firstSelectedEpisode() {
      if (this.selectedCells.size === 0) return null;
      const { season, episode } = this.parseCellKey(
        Array.from(this.selectedCells)[0],
      );
      return this.seriesMap?.[season]?.[episode] ? { season, episode } : null;
    },
    selectedPlayPath() {
      const sel = this.firstSelectedEpisode;
      return sel ? this.seriesMap[sel.season][sel.episode].path || null : null;
    },
    firstSelectedPosMs() {
      if (this.selectedCells.size === 0) return 0;
      // Use the lowest-numbered (season then episode) selected cell that has pos > 0.
      let bestMs = 0;
      let bestSeason = Infinity;
      let bestEpisode = Infinity;
      for (const key of this.selectedCells) {
        const { season, episode } = this.parseCellKey(key);
        const pos = this.seriesMap?.[season]?.[episode]?.pos;
        if (typeof pos !== "number" || pos <= 0) continue;
        if (
          season < bestSeason ||
          (season === bestSeason && episode < bestEpisode)
        ) {
          bestSeason = season;
          bestEpisode = episode;
          bestMs = pos;
        }
      }
      return bestMs;
    },
    firstSelectedPosStr() {
      return this.fmtPosMs(this.firstSelectedPosMs);
    },
  },

  watch: {
    async mapShow(newShow, oldShow) {
      this.showHistory = false;
      const showChanged = (newShow?.name || null) !== (oldShow?.name || null);
      if (showChanged) {
        this.selectedSeasons = new Set();
        this.selectedCells = new Set();
        this.selectionSeason = null;
        this.lastSelectedCell = null;
        this.selectedEpisode = null;
        this.episodeInfo = null;
        this.mapImageExpanded = false;
        this.extrasOpen = false;
      }
      if (newShow && newShow.name) {
        this.seasonStates = {}; // Clear season states when show changes
        await this.loadTvdbData();
        if (!this.mapShow) return;
        this.$nextTick(() => {
          this.updateMapPanBounds();
        });
      }
    },
    seriesMapSeasons() {
      this.$nextTick(() => {
        this.updateMapPanBounds();
      });
    },
    seriesMapEpis() {
      this.$nextTick(() => {
        this.updateMapPanBounds();
      });
    },
    seriesMap() {
      // Triggered when seriesMap reference changes (e.g., from disk change refresh)
      this.seasonStates = {}; // Clear season states when map data changes
      this.mapUpdateKey++; // Increment key to force re-render
      this.$nextTick(() => {
        this.updateMapPanBounds();
      });
    },
  },

  emits: [
    "reload-shows",
    "prune",
    "episode-click",
    "delete-episodes",
    "season-watched",
    "season-delete",
    "open-intro",
  ],

  async mounted() {
    if (this.mapShow && this.mapShow.name) {
      await this.loadTvdbData();
    }
    this.$nextTick(() => {
      this.updateMapPanBounds();
    });
    window.addEventListener("resize", this.updateMapPanBounds);
    evtBus.on("tvdbDataReady", this.onTvdbDataReady);
  },

  beforeUnmount() {
    window.removeEventListener("resize", this.updateMapPanBounds);
    evtBus.off("tvdbDataReady", this.onTvdbDataReady);
    this.stopArrowPan();
    this.stopMapPanLoop();
  },

  methods: {
    // Ask the server exactly what it would do, show the whole list, and only
    // act once it is confirmed. Two of the four steps move files, so nothing
    // here runs on the click alone.
    async onGapchkClick() {
      const show = this.mapShow;
      if (!show?.id) return;
      this.gapchkFlash = true;
      try {
        const preview = await srvr.gapchkPreview(show.name);
        if (!preview?.success) {
          this.gapchkResult = `Could not read the plan: ${preview?.error || "unknown error"}`;
          return;
        }
        this.gapchkActions = preview.actions || [];
        this.gapchkStrays = preview.strays || [];
        this.gapchkConfirmShow = show.name;
      } finally {
        setTimeout(() => {
          this.gapchkFlash = false;
        }, 750);
      }
    },

    // Silence every gap-check error on the selected episodes -- missing file,
    // resolution drop, watch gap, stray. Each is held only until that
    // episode's own gap result changes, at which point it is dropped.
    async onIgnoreGapsClick() {
      const show = this.mapShow;
      if (!show?.name || !this.canIgnoreGaps) return;
      const episodes = [];
      for (const key of this.selectedCells) {
        const { season, episode } = this.parseCellKey(key);
        if (season == null || episode == null) continue;
        episodes.push({ season, episode });
      }
      if (episodes.length === 0) return;
      this.ignoreGapsFlash = true;
      setTimeout(() => {
        this.ignoreGapsFlash = false;
      }, 750);
      const remove = this.ignoreGapsRemoves;
      const r = await srvr.ignoreGaps(show.name, episodes, remove);
      if (r?.success) show.ignoreGaps = r.ignoreGaps;
      this.gapchkResult = !r?.success
        ? `ignore failed: ${r?.error || "unknown error"}`
        : remove
          ? `no longer ignoring ${r.removed} episode(s) for gap checks`
          : `ignoring ${r.added} episode(s) for gap checks`;
      setTimeout(() => {
        this.gapchkResult = "";
      }, 8000);
      if (r?.success && show.id) {
        await srvr.triggerShowGapCheck(show.id, show.name);
      }
    },

    // Dialog's Ignore: silence every stray this show has and close without
    // running any of the actions.
    async ignoreGapsFromDialog() {
      const showName = this.gapchkConfirmShow;
      const show = this.mapShow;
      const episodes = this.gapchkStrays.map((s) => ({
        season: s.season,
        episode: s.episode,
      }));
      this.gapchkConfirmShow = null;
      if (!showName || episodes.length === 0) return;
      const r = await srvr.ignoreGaps(showName, episodes);
      this.gapchkResult = r?.success
        ? `ignoring ${r.added} episode(s) for gap checks — nothing else was done`
        : `ignore failed: ${r?.error || "unknown error"}`;
      setTimeout(() => {
        this.gapchkResult = "";
      }, 8000);
      if (r?.success && show?.id) {
        await srvr.triggerShowGapCheck(show.id, showName);
      }
    },

    // Everything that will not happen on its own, in the order that lets each
    // step feed the next: quarantine the non-aired files first, which can
    // leave a duplicate folder holding nothing but artwork, which the folder
    // merge can then remove. Then drop the lasting note and re-run the gap
    // check last, so the note is rewritten only if something is still wrong.
    async runGapchkActions() {
      const showName = this.gapchkConfirmShow;
      const show = this.mapShow;
      this.gapchkConfirmShow = null;
      if (!showName || !show?.id) return;
      try {
        const q = await srvr.strayEpisodeQuarantine(showName);
        const m = await srvr.dupeFolderMerge(showName);
        // After the quarantine, so only the files it chose to leave behind
        // are the ones being accepted.
        const a = await srvr.acceptStrays(showName);
        if (show.strayNote) await srvr.clearStrayNote(showName);
        await srvr.triggerShowGapCheck(show.id, showName);
        const movedVideos = (q?.results || [])
          .filter((r) => r.ok)
          .reduce((n, r) => n + (r.videos || 0), 0);
        this.gapchkResult =
          `quarantined ${movedVideos} video(s), merged ${m?.merged || 0} folder(s),` +
          ` accepted ${a?.accepted || 0} stray(s) — gap check re-running`;
      } catch (e) {
        this.gapchkResult = `failed: ${e.message}`;
      }
      setTimeout(() => {
        this.gapchkResult = "";
      }, 8000);
    },

    async onPruneClick(e) {
      unilog(2658, `Prune clicked for ${this.mapShow?.name}: isTrusted=${e?.isTrusted} detail=${e?.detail} pointerType=${e?.pointerType}`);
      const confirmed = await confirmDialog(
        `Delete watched files for ${this.mapShow?.name}?`,
      );
      unilog(2659, `Prune confirm for ${this.mapShow?.name}: ${confirmed ? "OK" : "Cancel"}`);
      if (!confirmed) return;
      this.pruneFlash = true;
      this.$emit("prune", this.mapShow);
      setTimeout(() => {
        this.pruneFlash = false;
      }, 750);
    },

    onTvdbDataReady({ show, tvdbData }) {
      if (!tvdbData || !this.mapShow) return;
      if (show?.name === this.mapShow.name && !this.tvdbData) {
        this.tvdbData = tvdbData;
      }
    },

    noop() {},

    qualityChar(q) {
      if (!q) return "0";
      return resolutionDigit(q);
    },

    async handleNotInLibraryClick(event) {
      // Ctrl-click on "Not In Library": create the show folder, which puts it in the library.
      if (!event?.ctrlKey) return;

      const showName = String(this.mapShow?.name || "").trim();
      const tvdbId = String(
        this.mapShow?.tvdbId ||
          this.tvdbData?.tvdbId ||
          this.tvdbData?.tvdb_id ||
          "",
      ).trim();
      const seasons = Array.isArray(this.seriesMapSeasons)
        ? this.seriesMapSeasons
            .map((n) => Number(n))
            .filter((n) => Number.isFinite(n) && n > 0)
            .sort((a, b) => a - b)
        : [];

      if (!showName) return;
      if (!tvdbId) {
        unilog(2563, `Map: Not In Library ctrl-click missing tvdbId for ${showName}`);
        await alertDialog("Missing TvdbId; cannot create show folder.");
        return;
      }
      if (
        !this.tvdbData ||
        typeof this.tvdbData !== "object" ||
        Object.keys(this.tvdbData).length === 0
      ) {
        await this.loadTvdbData();
      }
      const hasTvdbData =
        !!this.tvdbData &&
        typeof this.tvdbData === "object" &&
        Object.keys(this.tvdbData).length > 0;
      if (!hasTvdbData) {
        unilog(2564, `Map: Not In Library ctrl-click missing tvdbData for ${showName} tvdbId=${tvdbId}`);
        await alertDialog("Missing TVDB data; cannot create show folder.");
        return;
      }

      const ok = await confirmDialog(
        `Create the show folder for "${showName}" and add it to the library?`,
      );
      if (!ok) return;

      this.mapWorking = true;
      this.mapWorkingTitle = "Creating show folder:";
      this.mapWorkingShowName = showName;
      this.mapWorkingStatus = "Starting...";

      const setStatus = (txt) => {
        this.mapWorkingStatus = String(txt || "");
        unilog(2565, `Map: Not In Library progress: ${showName} ${this.mapWorkingStatus}`);
        evtBus.emit("setLibraryProgress", this.mapWorkingStatus);
      };

      try {
        const res = await showData.createShowFolder({
          showName,
          tvdbId,
          seriesMapSeasons: seasons,
          tvdbData: this.tvdbData,
          onStatus: setStatus,
          createTimeoutMs: 15000,
        });

        if (!res?.createdFolder) {
          unilog(2566, `Map: createShowFolder failed for ${showName} tvdbId=${tvdbId}: ${JSON.stringify(res)}`);
          await alertDialog(res?.err || "Failed to create show folder.");
          return;
        }

        setStatus("Reloading shows...");
        // Trigger list reload so the show shows up in the library.
        // Wait for List.newShows() to finish (web-add does this inline).
        await new Promise((resolve) => {
          let done = false;
          const finish = () => {
            if (done) return;
            done = true;
            resolve();
          };

          const timeoutMs = 60000;
          const t = setTimeout(() => {
            unilog(
              1020,
              "Map: timed out waiting for show reload after library-refresh-complete",
            );
            finish();
          }, timeoutMs);

          evtBus.emit("library-refresh-complete", {
            onDone: () => {
              clearTimeout(t);
              finish();
            },
          });
        });

        // Enqueue just the new show for processing
        await srvr
          .triggerShowSelect(showName)
          .catch((err) => unilog(1021, "triggerShowSelect failed:", err));
      } finally {
        this.mapWorking = false;
        this.mapWorkingTitle = "";
        this.mapWorkingShowName = "";
        this.mapWorkingStatus = "";
        evtBus.emit("setLibraryProgress", "");
      }
    },

    handleMapPointerDown(event) {
      if (!event) return;
      // Only handle touch/pen drag as "scroll". Mouse drag isn't expected UX here.
      const pt = event.pointerType || "";
      if (pt !== "touch" && pt !== "pen") return;

      this.stopArrowPan();
      this.stopMapPanLoop();
      this.updateMapPanBounds();

      this.mapTouchActive = true;
      this.mapTouchPointerId = event.pointerId != null ? event.pointerId : -1;
      this.mapTouchLastX = event.clientX || 0;
      this.mapTouchLastY = event.clientY || 0;
      this.mapTouchMoved = false;
      this.mapTouchMovedDist = 0;

      try {
        if (
          event.currentTarget &&
          typeof event.currentTarget.setPointerCapture === "function" &&
          event.pointerId != null
        ) {
          event.currentTarget.setPointerCapture(event.pointerId);
        }
      } catch (_) {
        // ignore
      }
    },

    handleMapPointerMove(event) {
      if (!this.mapTouchActive) return;
      if (!event) return;
      if (
        this.mapTouchPointerId !== -1 &&
        event.pointerId != null &&
        event.pointerId !== this.mapTouchPointerId
      )
        return;

      // Prevent the browser from doing page scroll/gesture handling.
      try {
        event.preventDefault();
      } catch (_) {
        /* ignore */
      }

      this.updateMapPanBounds();

      const x = event.clientX || 0;
      const y = event.clientY || 0;
      const dx = x - this.mapTouchLastX;
      const dy = y - this.mapTouchLastY;
      this.mapTouchLastX = x;
      this.mapTouchLastY = y;

      const movedThis = Math.abs(dx) + Math.abs(dy);
      this.mapTouchMovedDist += movedThis;
      if (!this.mapTouchMoved && this.mapTouchMovedDist >= 4)
        this.mapTouchMoved = true;

      // Native-scroll semantics: finger left => reveal right (scrollLeft increases).
      this.mapScrollLeft = this.clamp(
        (this.mapScrollLeft || 0) - dx,
        0,
        this.mapMaxScrollLeft || 0,
      );
      this.mapDesiredLeft = this.mapScrollLeft;

      // Finger up => reveal lower rows (scrollTop increases).
      this.mapScrollTop = this.clamp(
        (this.mapScrollTop || 0) - dy,
        0,
        this.mapMaxScrollTop || 0,
      );
    },

    handleMapPointerUp(event) {
      if (!this.mapTouchActive) return;
      if (
        event?.pointerId != null &&
        this.mapTouchPointerId !== -1 &&
        event.pointerId !== this.mapTouchPointerId
      )
        return;

      if (this.mapTouchMoved) {
        // A click can fire after touch drag; suppress the close action briefly.
        this.mapTouchSuppressClickUntil = Date.now() + 300;
      }
      this.mapTouchActive = false;
      this.mapTouchPointerId = -1;
    },

    clamp(val, min, max) {
      return Math.min(max, Math.max(min, val));
    },

    updateMapPanBounds() {
      const header = this.$refs.mapHeader;
      const viewport = this.$refs.mapBodyViewport;
      const table = this.$refs.mapBodyTable;
      if (header) {
        const hh = header.offsetHeight || 0;
        if (hh && hh !== this.mapHeaderH) this.mapHeaderH = hh;
      }
      if (!viewport || !table) return;

      const vw = viewport.clientWidth || 0;
      const vh = viewport.clientHeight || 0;
      const tw = table.offsetWidth || 0;
      const th = table.offsetHeight || 0;

      this.mapMaxScrollLeft = Math.max(0, tw - vw);
      this.mapMaxScrollTop = Math.max(0, th - vh);

      this.mapScrollLeft = this.clamp(
        this.mapScrollLeft,
        0,
        this.mapMaxScrollLeft,
      );
      this.mapScrollTop = this.clamp(
        this.mapScrollTop,
        0,
        this.mapMaxScrollTop,
      );

      this.mapDesiredLeft = this.clamp(
        this.mapDesiredLeft,
        0,
        this.mapMaxScrollLeft,
      );
    },

    stopMapPanLoop() {
      this.mapPanLastTs = 0;
      if (this.mapPanRafId) {
        cancelAnimationFrame(this.mapPanRafId);
        this.mapPanRafId = 0;
      }
    },

    ensureMapPanLoop() {
      if (this.mapPanRafId) return;

      const tick = (ts) => {
        if (!this.mapPanLastTs) this.mapPanLastTs = ts;
        let dt = Math.max(0, (ts - this.mapPanLastTs) / 1000);
        this.mapPanLastTs = ts;
        dt = Math.min(dt, 0.05);

        // If holding an arrow, move the desired X smoothly toward the target.
        if (this.arrowPanActive && this.arrowPanDir !== 0) {
          const delta = MAP_ARROW_PAN_PX_PER_SEC * dt * this.arrowPanDir;
          const next = this.mapDesiredLeft + delta;
          if (this.arrowPanDir > 0) {
            this.mapDesiredLeft = Math.min(next, this.arrowPanTargetLeft);
            if (this.mapDesiredLeft >= this.arrowPanTargetLeft)
              this.stopArrowPan();
          } else {
            this.mapDesiredLeft = Math.max(next, this.arrowPanTargetLeft);
            if (this.mapDesiredLeft <= this.arrowPanTargetLeft)
              this.stopArrowPan();
          }
        }

        // Ease current toward desired.
        const alpha = 1 - Math.exp(-dt / MAP_PAN_SMOOTH_TAU_SEC);
        this.mapScrollLeft =
          this.mapScrollLeft +
          (this.mapDesiredLeft - this.mapScrollLeft) * alpha;

        const doneX = Math.abs(this.mapDesiredLeft - this.mapScrollLeft) < 0.25;
        if (!this.arrowPanActive && doneX) {
          this.mapScrollLeft = this.mapDesiredLeft;
          this.stopMapPanLoop();
          return;
        }

        this.mapPanRafId = requestAnimationFrame(tick);
      };

      this.mapPanRafId = requestAnimationFrame(tick);
    },

    handleMapWheel(event) {
      if (this.simpleMode) return;
      if (!event) return;
      // Vertical pan only.
      this.updateMapPanBounds();
      // On Windows mouse wheels, one notch often produces a fairly large deltaY.
      // Scale it down so one wheel "click" pans roughly one row.
      const dy = event.deltaY || 0;
      const scaledDy = dy * 0.125;
      this.mapScrollTop = this.clamp(
        this.mapScrollTop + scaledDy,
        0,
        this.mapMaxScrollTop,
      );
    },

    startArrowPan(event, dir) {
      if (this.simpleMode) return;
      if (dir !== -1 && dir !== 1) return;

      // If we're already at the end, do nothing.
      if (dir < 0 && !this.canPanLeft) return;
      if (dir > 0 && !this.canPanRight) return;

      this.updateMapPanBounds();

      // Sync desired with current before starting a new pan.
      this.mapDesiredLeft = this.clamp(
        this.mapDesiredLeft || this.mapScrollLeft,
        0,
        this.mapMaxScrollLeft,
      );

      // Press-and-hold should pan continuously to the edge.
      const target = dir > 0 ? this.mapMaxScrollLeft || 0 : 0;

      this.arrowPanActive = true;
      this.arrowPanDir = dir;
      this.arrowPanTargetLeft = target;
      this.ensureMapPanLoop();

      try {
        if (
          event?.currentTarget &&
          typeof event.currentTarget.setPointerCapture === "function" &&
          event.pointerId != null
        ) {
          event.currentTarget.setPointerCapture(event.pointerId);
        }
      } catch (_) {
        // ignore
      }

      // Movement happens inside the shared map pan loop.
    },

    stopArrowPan() {
      this.arrowPanActive = false;
      this.arrowPanDir = 0;
    },

    scrollMapToLeft() {
      // Legacy: click-jump behavior removed in favor of press-and-hold.
    },

    scrollMapToRight() {
      // Legacy: click-jump behavior removed in favor of press-and-hold.
    },

    async loadTvdbData() {
      try {
        // Always load all shows (hasLibrary=0) to include those outside the library.
        // Go through tvdb.getAllTvdb every time so we track the shared cache
        // across clearCache() instead of holding a stale private copy.
        const allTvdb = await tvdb.getAllTvdb(0);
        if (this.mapShow && this.mapShow.name) {
          this.tvdbData = allTvdb[this.mapShow.name];
        }
      } catch (err) {
        unilog(1022, `loadTvdbData error for ${this.mapShow?.name}:`, err);
      }
    },
    formatEpisodeAired(aired) {
      return aired ? String(aired).replace(/-/g, "/") : "";
    },
    displayEpisodeTitle(name) {
      const title = String(name || "").trim();
      if (!title) return "";
      return /^(season|episode)\s+\d+$/i.test(title) ? "" : title;
    },
    cellKey(season, episode) {
      return `${season}.${episode}`;
    },
    flashCopiedSeason(season) {
      this.copiedSeason = season;
      setTimeout(() => {
        if (this.copiedSeason === season) this.copiedSeason = null;
      }, 300);
    },
    flashCopiedCell(key) {
      this.copiedCellKey = key;
      setTimeout(() => {
        if (this.copiedCellKey === key) this.copiedCellKey = null;
      }, 300);
    },
    getMapShowFolder() {
      const showPath = String(this.mapShow?.path || "").trim();
      if (showPath) {
        const parts = showPath.split("/").filter(Boolean);
        const last = parts[parts.length - 1];
        if (last) return last;
      }
      return String(this.mapShow?.name || "").trim();
    },
    getSeasonClipboardPath(season) {
      const showFolder = this.getMapShowFolder();
      if (!showFolder) return "";
      return `${showFolder}/Season ${season}`;
    },
    getEpisodeClipboardPath(season, episode) {
      const episodePath = String(
        this.seriesMap?.[season]?.[episode]?.path || "",
      ).trim();
      const showFolder = this.getMapShowFolder();
      if (!episodePath || !showFolder) return "";

      const marker = `/${showFolder}/`;
      const markerIdx = episodePath.indexOf(marker);
      if (markerIdx !== -1) {
        return episodePath.slice(markerIdx + 1);
      }

      const parts = episodePath.split("/").filter(Boolean);
      const fileName = parts[parts.length - 1] || "";
      if (!fileName) return "";
      return `${showFolder}/Season ${season}/${fileName}`;
    },
    async copyTextToClipboard(text) {
      if (!text) return false;
      try {
        await navigator.clipboard.writeText(text);
        return true;
      } catch (err) {
        unilog(1023, "Copy failed", err);
        return false;
      }
    },
    async handleSeasonAltClick(event, season) {
      event?.preventDefault?.();
      event?.stopPropagation?.();
      const path = this.getSeasonClipboardPath(season);
      const ok = await this.copyTextToClipboard(path);
      if (ok) this.flashCopiedSeason(season);
    },
    async handleEpisodeAltClick(event, mapShow, season, episode) {
      event?.preventDefault?.();
      event?.stopPropagation?.();
      const path = this.getEpisodeClipboardPath(season, episode);
      const ok = await this.copyTextToClipboard(path);
      if (ok) this.flashCopiedCell(this.cellKey(season, episode));
    },
    parseCellKey(key) {
      const [season, episode] = String(key || "")
        .split(".")
        .map(Number);
      return { season, episode };
    },
    formatSelectedEpisode(selectedEpisode) {
      if (!selectedEpisode?.s || !selectedEpisode?.e) return "";
      return `(S${String(selectedEpisode.s).padStart(2, "0")}E${String(selectedEpisode.e).padStart(2, "0")})`;
    },
    // Resume position in ms -> "mm:ss", suppressing a leading 0,
    // a "0:" minutes part, and the "0:0" leading zero on sub-10-second values.
    fmtPosMs(ms) {
      if (!ms || ms <= 0) return "";
      const totalSec = Math.floor(ms / 1000);
      const min = Math.floor(totalSec / 60);
      const sec = totalSec % 60;
      if (min > 0) return `${min}:${String(sec).padStart(2, "0")}`;
      return `${sec}`;
    },
    clearMapSelectionDetails() {
      this.showEpisodePane = false;
      this.selectedEpisode = null;
      this.episodeInfo = null;
      this.mapImageExpanded = false;
      this.episodeInfoRequestId += 1;
    },
    getFirstSelectedCellTarget() {
      if (this.selectedCells.size === 0) return null;
      const firstKey = Array.from(this.selectedCells)[0];
      const { season, episode } = this.parseCellKey(firstKey);
      // Season 0 is a season like any other.
      if (season == null || Number.isNaN(season) || !episode) return null;
      return { key: firstKey, season, episode };
    },
    toggleExtrasPane() {
      if (this.extrasOpen) {
        this.extrasOpen = false;
        return;
      }
      this.clearMapSelectionDetails();
      this.extrasOpen = true;
    },
    async toggleEpisodePane() {
      this.extrasOpen = false;
      const target = this.getFirstSelectedCellTarget();
      if (!target) return;

      if (
        this.showEpisodePane &&
        this.selectedEpisode?.s === target.season &&
        this.selectedEpisode?.e === target.episode
      ) {
        this.clearMapSelectionDetails();
        return;
      }

      this.showEpisodePane = true;
      await this.selectEpisode(target.season, target.episode);
    },
    syncOpenEpisodePaneToSelection() {
      if (!this.showEpisodePane) return;

      const target = this.getFirstSelectedCellTarget();
      if (!target) {
        this.clearMapSelectionDetails();
        return;
      }

      if (
        this.selectedEpisode?.s === target.season &&
        this.selectedEpisode?.e === target.episode &&
        this.episodeInfo
      ) {
        return;
      }

      this.showEpisodePane = true;
      this.selectEpisode(target.season, target.episode);
    },
    getSeasonEpisodeNumbers(season) {
      return this.seriesMapEpis.filter(
        (episode) => this.seriesMap?.[season]?.[episode],
      );
    },
    getSelectedMapTargets() {
      if (this.selectedCells.size > 0) {
        return Array.from(this.selectedCells)
          .map((key) => {
            const { season, episode } = this.parseCellKey(key);
            return { season, episode };
          })
          .sort((a, b) => a.season - b.season || a.episode - b.episode);
      }

      const targets = [];
      for (const season of this.seriesMapSeasons) {
        if (!this.selectedSeasons.has(season)) continue;
        for (const episode of this.getSeasonEpisodeNumbers(season)) {
          targets.push({ season, episode });
        }
      }
      return targets;
    },
    async selectEpisode(season, episode) {
      if (!this.mapShow?.name || season == null || !episode) return;

      this.selectedEpisode = { s: season, e: episode };
      this.mapImageExpanded = false;
      this.episodeInfo = null;

      const reqId = ++this.episodeInfoRequestId;

      // A season 0 episode's overview and image come from TVDB, whose
      // numbering they share; the rest of its card is the show record's
      // (specialFacts).
      if (season === 0) {
        const ep = this.tvdbData?.episodeData?.[0]?.[episode - 1];
        try {
          const data = await srvr.getSpecialInfo({
            showName: this.mapShow.name,
            episode,
          });
          if (reqId !== this.episodeInfoRequestId) return;
          this.episodeInfo = {
            image: data?.image ?? null,
            overview: data?.overview ?? null,
            name: ep?.title ?? null,
            aired: ep?.aired ?? null,
            runtime: ep?.runtime ?? null,
          };
        } catch (err) {
          if (reqId !== this.episodeInfoRequestId) return;
          unilog(2856, `getSpecialInfo failed for ${this.mapShow?.name} S00E${episode}: ${err?.message ?? err}`);
          this.episodeInfo = {
            image: null,
            overview: null,
            name: ep?.title ?? null,
            aired: ep?.aired ?? null,
            runtime: ep?.runtime ?? null,
          };
        }
        return;
      }

      try {
        const data = await srvr.getTmdb({
          showName: this.mapShow.name,
          year: null,
          season,
          episode,
        });
        if (reqId !== this.episodeInfoRequestId) return;
        this.episodeInfo = {
          image: data?.image ?? null,
          overview: data?.overview ?? null,
          name: data?.name ?? null,
          aired: data?.aired ?? null,
          runtime: data?.runtime ?? null,
        };
      } catch (err) {
        if (reqId !== this.episodeInfoRequestId) return;
        unilog(
          1024,
          `selectEpisode getTmdb error for ${this.mapShow?.name}:`,
          err,
        );
        this.episodeInfo = {
          image: null,
          overview: null,
          name: null,
          aired: null,
          runtime: null,
        };
      }
    },
    selectSingleEpisode(season, episode) {
      if (!this.mapShow?.name || season == null || !episode) return;
      if (!this.seriesMap?.[season]?.[episode]) return;

      const key = this.cellKey(season, episode);
      this.selectedSeasons = new Set();
      this.selectedCells = new Set([key]);
      this.selectionSeason = String(season);
      this.lastSelectedCell = key;
      this.syncOpenEpisodePaneToSelection();
    },
    buildSelectedEpisodeActionEvent(overrides = {}) {
      return {
        stopPropagation() {},
        preventDefault() {},
        altKey: false,
        shiftKey: false,
        ctrlKey: false,
        ...overrides,
      };
    },
    performEpisodeWatch(event, mapShow, season, episode) {
      this.$emit("episode-click", event, mapShow, season, episode);
    },
    performEpisodeDelete(event, mapShow, season, episode) {
      this.$emit("episode-click", event, mapShow, season, episode);
    },
    handleMapIntroClick() {
      if (this.selectedCells.size === 0) return;
      const firstKey = Array.from(this.selectedCells)[0];
      const { season, episode } = this.parseCellKey(firstKey);
      // Season 0 takes no part in intro marking.
      if (season === 0) return;
      const cell = this.seriesMap?.[season]?.[episode];
      const path = cell?.path || null;
      if (!path) return;
      this.$emit("open-intro", {
        show: this.mapShow,
        path,
        source: "map",
        season,
        episode,
      });
    },
    // Open the tor pane and search only for the episodes selected here. The
    // seasons of those episodes restrict the provider query; the episode list
    // itself filters the results.
    handleMapTorClick() {
      if (this.selectedCells.size === 0) return;
      const episodes = Array.from(this.selectedCells)
        .map((key) => this.parseCellKey(key))
        .filter(
          ({ season, episode }) =>
            Number.isFinite(season) && Number.isFinite(episode),
        )
        .sort((a, b) => a.season - b.season || a.episode - b.episode)
        .map(
          ({ season, episode }) =>
            `S${String(season).padStart(2, "0")}E${String(episode).padStart(2, "0")}`,
        );
      if (episodes.length === 0) return;
      evtBus.emit("torSearchEpisodes", { show: this.mapShow, episodes });
    },
    async handleClearPositions() {
      if (!this.mapShow?.name) return;
      const cells = [];
      for (const key of this.selectedCells) {
        const { season, episode } = this.parseCellKey(key);
        const ep = this.seriesMap?.[season]?.[episode];
        if (!ep || !ep.pos) continue;
        cells.push({ season, episode });
      }
      if (cells.length === 0) return;
      this.posFlash = true;
      setTimeout(() => {
        this.posFlash = false;
      }, 750);
      const resp = await srvr.clearEpisodePositions(this.mapShow.name, cells);
      if (!resp?.ok) {
        unilog(
          1025,
          `clearEpisodePositions failed for ${this.mapShow.name}`,
          resp,
        );
        return;
      }
      // Update in-memory seriesMap so cells immediately drop their pos/p display.
      for (const { season, episode } of resp.cleared || []) {
        const ep = this.seriesMap?.[season]?.[episode];
        if (ep) ep.pos = 0;
      }
      // Notify list.vue to sync the Position filter.
      if (resp.episodeData && this.mapShow?.name) {
        evtBus.emit("episodeDataUpdated", {
          showName: this.mapShow.name,
          episodeData: resp.episodeData,
        });
      }
      // Force re-render of the map table cells.
      this.mapUpdateKey++;
    },
    selectNextEpisodeWithFile(currentSeason, currentEpisode) {
      if (
        this.mapShow?.inLibrary === false ||
        this.mapShow?.inLinda ||
        this.mapShow?.seasonIntros != null
      ) {
        return null;
      }
      const seasons = this.seriesMapSeasons;
      const epis = this.seriesMapEpis;
      if (!seasons || !epis) return null;
      let found = false;
      for (const s of seasons) {
        for (const e of epis) {
          if (!found) {
            if (s === currentSeason && e === currentEpisode) found = true;
            continue;
          }
          // Season 0 takes no part in intro marking.
          if (s === 0) continue;
          const ep = this.seriesMap?.[s]?.[e];
          const needsIntro = !!ep && !ep.played;
          if (needsIntro && ep?.path && !ep?.noFile) {
            this.selectedSeasons = new Set();
            this.selectedCells = new Set([`${s}.${e}`]);
            return { path: ep.path, season: s, episode: e };
          }
        }
      }
      return null;
    },
    getNextEpisodeWithFile(currentSeason, currentEpisode) {
      const seasons = this.seriesMapSeasons;
      const epis = this.seriesMapEpis;
      if (!seasons || !epis) return null;
      let found = false;
      for (const s of seasons) {
        for (const e of epis) {
          if (!found) {
            if (s === currentSeason && e === currentEpisode) found = true;
            continue;
          }
          // Season 0 takes no part in intro marking.
          if (s === 0) continue;
          const ep = this.seriesMap?.[s]?.[e];
          if (ep?.path && !ep?.noFile) {
            this.selectedSeasons = new Set();
            this.selectedCells = new Set([`${s}.${e}`]);
            return { path: ep.path, season: s, episode: e };
          }
        }
      }
      return null;
    },
    handleSelectedWatch() {
      const targets = this.getSelectedMapTargets();
      if (targets.length === 0) return;
      // Column selection: set every aired episode to one value -- the
      // majority's when mixed, else the opposite of what they all are.
      if (this.selectedCells.size === 0) {
        const aired = targets.filter(
          ({ season, episode }) =>
            !this.seriesMap?.[season]?.[episode]?.unaired,
        );
        const isPlayed = ({ season, episode }) =>
          !!this.seriesMap?.[season]?.[episode]?.played;
        const w = aired.filter(isPlayed).length;
        const watched =
          w === aired.length ? false : w === 0 || w * 2 >= aired.length;
        for (const target of aired) {
          if (isPlayed(target) === watched) continue;
          this.$emit(
            "episode-click",
            this.buildSelectedEpisodeActionEvent({ shiftKey: true }),
            this.mapShow,
            target.season,
            target.episode,
            watched,
          );
        }
        return;
      }
      for (const target of targets) {
        this.performEpisodeWatch(
          this.buildSelectedEpisodeActionEvent({ shiftKey: true }),
          this.mapShow,
          target.season,
          target.episode,
        );
      }
    },
    handleSelectedDelete() {
      const targets = this.getSelectedMapTargets();
      if (targets.length === 0) return;
      this.$emit("delete-episodes", this.mapShow, targets);
    },
    // Plays the selected episode in the browser.
    handleSelectedPlay() {
      const sel = this.firstSelectedEpisode;
      if (!this.selectedPlayPath) return;
      srvr.playInTab(this.mapShow, sel.season, sel.episode);
    },
    // Same as the info pane's TV button -- the tvapprc remote's Shows button
    // and a click on this show over there -- but naming the map's selected
    // episode so tvapp plays it instead of the show's own next-up pick.
    async handleSelectedTv() {
      const sel = this.firstSelectedEpisode;
      const showName = this.mapShow?.name;
      if (!sel || !showName) return;
      fetch(
        `${config.tvTvUrl}/tv/showintvapp?showName=${encodeURIComponent(showName)}&season=${sel.season}&episode=${sel.episode}`,
      ).catch(() => {});
    },
    handleEpisodePlainClick(event, mapShow, season, episode) {
      event?.preventDefault?.();

      event?.stopPropagation?.();

      const key = this.cellKey(season, episode);
      this.selectedSeasons = new Set();
      this.selectedCells = new Set([key]);
      this.selectionSeason = String(season);
      this.lastSelectedCell = key;
      this.syncOpenEpisodePaneToSelection();
    },
    handleEpisodeClick(event, mapShow, season, episode) {
      event?.preventDefault?.();

      event?.stopPropagation?.();

      const key = this.cellKey(season, episode);
      const seasonKey = String(season);

      if (this.selectedSeasons.size > 0) {
        this.selectedSeasons = new Set();
      }

      // ctrl-click adds cells from any season; only shift-ranges are limited
      // to a single season, so only they reset a cross-season selection.
      if (
        !event?.ctrlKey &&
        this.selectionSeason &&
        this.selectionSeason !== seasonKey &&
        !this.selectedCells.has(key)
      ) {
        this.selectedCells = new Set();
        this.selectionSeason = null;
      }

      if (!this.selectionSeason) {
        this.selectionSeason = seasonKey;
      }

      if (event?.shiftKey && this.selectedCells.size === 0) {
        this.selectedCells = new Set([key]);
        this.selectionSeason = seasonKey;
        this.lastSelectedCell = key;
        this.syncOpenEpisodePaneToSelection();
        return;
      }

      if (
        event?.shiftKey &&
        this.lastSelectedCell &&
        this.selectionSeason === seasonKey
      ) {
        const { season: lastSeason, episode: lastEpisode } = this.parseCellKey(
          this.lastSelectedCell,
        );
        if (String(lastSeason) === seasonKey) {
          const idx1 = this.seriesMapEpis.findIndex((ep) => ep === lastEpisode);
          const idx2 = this.seriesMapEpis.findIndex((ep) => ep === episode);
          if (idx1 !== -1 && idx2 !== -1) {
            const start = Math.min(idx1, idx2);
            const end = Math.max(idx1, idx2);
            const next = new Set(this.selectedCells);
            for (const ep of this.seriesMapEpis.slice(start, end + 1)) {
              next.add(this.cellKey(season, ep));
            }
            this.selectedCells = next;
          }
        }
      } else if (event?.ctrlKey) {
        const next = new Set(this.selectedCells);
        if (next.has(key)) {
          next.delete(key);
          if (next.size === 0) this.selectionSeason = null;
        } else {
          next.add(key);
          this.selectionSeason = seasonKey;
        }
        this.selectedCells = next;
        this.lastSelectedCell = key;
      } else {
        this.selectedCells = new Set([key]);
        this.selectionSeason = seasonKey;
        this.lastSelectedCell = key;
      }

      this.syncOpenEpisodePaneToSelection();
    },
    handleSeasonPlainClick(event, season) {
      event?.preventDefault?.();
      if (this.simpleMode) {
        return;
      }
      event.stopPropagation();

      this.selectedCells = new Set();
      this.selectionSeason = null;
      this.lastSelectedCell = null;
      this.selectedSeasons = new Set([season]);
      this.syncOpenEpisodePaneToSelection();
    },
    handleSeasonClick(event, season) {
      event?.preventDefault?.();
      if (this.simpleMode) {
        return;
      }
      event.stopPropagation();

      this.selectedCells = new Set();
      this.selectionSeason = null;
      this.lastSelectedCell = null;

      const next = new Set(this.selectedSeasons);
      if (next.has(season)) next.delete(season);
      else next.add(season);
      this.selectedSeasons = next;
      this.syncOpenEpisodePaneToSelection();
    },
  },
};
</script>

<style scoped></style>
