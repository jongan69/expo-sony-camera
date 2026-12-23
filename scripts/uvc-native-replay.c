/* Test-only adapter around the exact hash-locked upstream stream.c functions.
 * No libusb/device access; the publish boundary records exact bytes. */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <assert.h>
#include <stddef.h>
#define LIKELY(x) (x)
#define UNLIKELY(x) (x)
#define UVC_DEBUG(...) ((void)0)
#define MARK(...) ((void)0)
#define UVC_STREAM_EOH 128
#define UVC_STREAM_ERR 64
#define UVC_STREAM_SCR 8
#define UVC_STREAM_PTS 4
#define UVC_STREAM_EOF 2
#define UVC_STREAM_FID 1
#define LIBUVC_XFER_META_BUF_SIZE 4096
#define UVC_FRAME_FORMAT_MJPEG 7
#define UVC_SET_CUR 1
#define UVC_GET_CUR 129
#define UVC_SUCCESS 0
#define UVC_ERROR_INVALID_MODE -51
#define UVC_ERROR_INVALID_PARAM -2
#define UVC_ERROR_BUSY -6
#define DW_TO_INT(p) ((uint32_t)(p)[0] | ((uint32_t)(p)[1]<<8) | ((uint32_t)(p)[2]<<16) | ((uint32_t)(p)[3]<<24))
typedef int uvc_error_t;
typedef struct { int is_isight; } uvc_device_handle_t;
typedef struct { uint8_t bInterfaceNumber,bFormatIndex,bFrameIndex; uint32_t dwMaxPayloadTransferSize,dwMaxVideoFrameSize; } uvc_stream_ctrl_t;
typedef struct { uint8_t bInterfaceNumber; } mock_interface_t;
typedef struct {
    int frame_format, fid, running;
    uint8_t sony_bulk_mjpeg_fragments, mjpeg_standard_fid_valid, mjpeg_standard_drop;
    mock_interface_t *stream_if;
    uint32_t pts,last_scr;
    size_t got_bytes,meta_got_bytes;
    uint8_t *outbuf,*meta_outbuf;
    uvc_device_handle_t *devh;
    uvc_stream_ctrl_t cur_ctrl;
} uvc_stream_handle_t;
static uint8_t *published; static size_t published_size,published_count;
static int set_return,get_return,wrong_format,query_calls;
static int uvc_query_stream_ctrl(uvc_device_handle_t *devh, uvc_stream_ctrl_t *ctrl, uint8_t probe, int request) {
    (void)devh;
    assert(probe==1 || request==UVC_SET_CUR);
    ++query_calls;
    if(request==UVC_SET_CUR) return set_return;
    assert(request==UVC_GET_CUR);
    if(get_return==0 && wrong_format) ctrl->bFormatIndex++;
    return get_return;
}
static void _uvc_swap_buffers(uvc_stream_handle_t *stream) {
    assert(stream->got_bytes <= stream->cur_ctrl.dwMaxVideoFrameSize);
    memcpy(published,stream->outbuf,stream->got_bytes);
    published_size=stream->got_bytes;
    published_count++;
    stream->got_bytes=stream->meta_got_bytes=0;
}
#include "pinned-functions.inc"
static uint8_t *buffer,*meta;
static uvc_device_handle_t device;
static mock_interface_t iface;
static uvc_stream_handle_t stream;
static void reset(size_t size) {
    memset(&stream,0,sizeof stream);
    stream.devh=&device; stream.stream_if=&iface; stream.frame_format=UVC_FRAME_FORMAT_MJPEG;
    stream.outbuf=buffer; stream.meta_outbuf=meta; stream.sony_bulk_mjpeg_fragments=1;
    stream.cur_ctrl.dwMaxVideoFrameSize=(uint32_t)size;
    published_size=published_count=0;
}
static void reset_standard(size_t size) {
    reset(size);stream.sony_bulk_mjpeg_fragments=0;
}
static void start_frame(const uint8_t *jpeg,size_t count,uint8_t flags) {
    uint8_t *transfer=malloc(count+2);
    assert(transfer);
    transfer[0]=2;transfer[1]=flags;
    memcpy(transfer+2,jpeg,count);
    _uvc_process_payload(&stream,transfer,count+2);
    free(transfer);
}
static void continuation(const uint8_t *jpeg,size_t start,size_t end,size_t step) {
    while(start<end) {
        size_t count=end-start<step?end-start:step;
        _uvc_process_payload(&stream,(uint8_t*)jpeg+start,count);
        start+=count;
    }
}
static int exact(const uint8_t *jpeg,size_t size) {
    return published_count==1 && published_size==size && memcmp(published,jpeg,size)==0;
}
static int failed;
static void positive(const char *name,int ok) {
    printf("%s %s\n",ok?"PASS":"FAIL",name);
    failed+=!ok;
}

int main(int argc,char **argv) {
    assert(argc==2);
    FILE *in=fopen(argv[1],"rb");assert(in);
    assert(fseek(in,0,SEEK_END)==0);
    long size=ftell(in);assert(size>32768 && size<2000000);rewind(in);
    uint8_t *jpeg=malloc((size_t)size);assert(jpeg);
    assert(fread(jpeg,1,size,in)==(size_t)size);fclose(in);
    assert(jpeg[0]==0xff && jpeg[1]==0xd8 && jpeg[size-2]==0xff && jpeg[size-1]==0xd9);
    buffer=malloc(size+32);published=malloc(size+32);meta=malloc(4096);
    assert(buffer&&published&&meta);
    reset(size+32);
    start_frame(jpeg,16382,UVC_STREAM_EOH|UVC_STREAM_EOF);
    positive("premature UVC EOF does not publish",published_count==0);
    continuation(jpeg,16382,size-1,16384);
    positive("split JPEG EOI remains pending",published_count==0);
    continuation(jpeg,size-1,size,1);
    positive("16KiB transfers and split EOI preserve exact JPEG bytes",exact(jpeg,size));
    reset(size+32);
    uint8_t malformed[]={255,UVC_STREAM_ERR,0x11,0x22};
    _uvc_process_payload(&stream,malformed,sizeof malformed);
    _uvc_process_payload(&stream,malformed,1);
    _uvc_process_payload(&stream,malformed,0);
    _uvc_process_payload(&stream,NULL,0);
    positive("malformed short header and zero-byte transfers emit no frame",published_count==0 && stream.got_bytes<=1);
    start_frame(jpeg,size,UVC_STREAM_EOH);
    positive("valid frame after ignored payloads is exact",exact(jpeg,size));
    reset(size+32);
    start_frame(jpeg,size-2,UVC_STREAM_EOH);
    uint8_t filler[34]={0};
    _uvc_process_payload(&stream,filler,sizeof filler);
    positive("frame cap discards truncated JPEG without EOI",published_count==0 && stream.got_bytes==0);
    start_frame(jpeg,size,UVC_STREAM_EOH);
    positive("same stream accepts next complete JPEG after cap discard",exact(jpeg,size));
    reset(size+32);start_frame(jpeg,1,UVC_STREAM_EOH);
    continuation(jpeg,1,size,16384);
    positive("SOI split over transfers preserves exact frame",exact(jpeg,size));
    reset(size+32);
    uint8_t partial[16384]={0}; partial[sizeof partial-1]=0xff;
    _uvc_process_payload(&stream,partial,sizeof partial);
    continuation(jpeg,1,size,16384);
    positive("SOI at real 16KiB transfer boundary preserves exact frame",exact(jpeg,size));
    reset(size+32);
    partial[sizeof partial-1]=0; partial[63]=0xff;
    _uvc_process_payload(&stream,partial,sizeof partial);
    positive("false SOI at search limit is not retained",stream.got_bytes==0);
    reset(size+32); start_frame(jpeg,1,UVC_STREAM_EOH);
    uint8_t bad[]={0x11,0x22}; _uvc_process_payload(&stream,bad,sizeof bad);
    start_frame(jpeg,size,UVC_STREAM_EOH);
    positive("false pending SOI recovers exact next frame",exact(jpeg,size));
    reset(size+32);start_frame(jpeg,size,UVC_STREAM_EOH);
    positive("fresh parser instance recovers exact next full frame",exact(jpeg,size));
    uvc_stream_ctrl_t control={.bFormatIndex=1,.bFrameIndex=2,.dwMaxPayloadTransferSize=16384};
    set_return=get_return=wrong_format=query_calls=0;
    positive("successful PROBE control with matching format",uvc_probe_stream_ctrl(&device,&control)==UVC_SUCCESS && query_calls==2);
    wrong_format=1;query_calls=0;
    positive("GET_CUR returning mismatched format rejects negotiation",uvc_probe_stream_ctrl(&device,&control)==UVC_ERROR_INVALID_MODE && query_calls==2 && control.bFormatIndex==1);
    control.bFormatIndex=1;wrong_format=0;set_return=get_return=-1;query_calls=0;
    positive("failed SET_CUR aborts before GET and does not mutate request",uvc_probe_stream_ctrl(&device,&control)==-1 && query_calls==1 && control.bFormatIndex==1);
    set_return=0;get_return=-1;query_calls=0;
    positive("failed GET_CUR propagates error and does not mutate request",uvc_probe_stream_ctrl(&device,&control)==-1 && query_calls==2 && control.bFormatIndex==1);
    reset(size+32); iface.bInterfaceNumber=3;control.bInterfaceNumber=3;
    set_return=-1;query_calls=0;
    positive("COMMIT transport error returned without replacing active control",uvc_stream_ctrl(&stream,&control)==-1 && stream.cur_ctrl.bFormatIndex==0 && query_calls==1);
    set_return=0;query_calls=0;
    positive("successful COMMIT applies control atomically",uvc_stream_ctrl(&stream,&control)==UVC_SUCCESS && stream.cur_ctrl.bFormatIndex==control.bFormatIndex && query_calls==1);
    stream.running=1;query_calls=0;
    positive("running stream refuses COMMIT without touching transport",uvc_stream_ctrl(&stream,&control)==UVC_ERROR_BUSY && query_calls==0);
    reset(64);stream.frame_format=1;
    uint8_t non_mjpeg[]={2,UVC_STREAM_EOH|UVC_STREAM_EOF,0x11,0x22};
    _uvc_process_payload(&stream,non_mjpeg,sizeof non_mjpeg);
    positive("non-MJPEG EOF behavior remains unchanged",published_count==1 && published_size==2 && published[0]==0x11 && published[1]==0x22);
    positive("explicit Sony bulk 720p USB2 selector only",
        _uvc_use_sony_bulk_mjpeg_fragments(0x054c,0,UVC_FRAME_FORMAT_MJPEG,1280,720,1) &&
        !_uvc_use_sony_bulk_mjpeg_fragments(0x054c,1,UVC_FRAME_FORMAT_MJPEG,1280,720,1) &&
        !_uvc_use_sony_bulk_mjpeg_fragments(0x054c,0,UVC_FRAME_FORMAT_MJPEG,1280,720,0) &&
        !_uvc_use_sony_bulk_mjpeg_fragments(0x054c,0,UVC_FRAME_FORMAT_MJPEG,1920,1080,1) &&
        !_uvc_use_sony_bulk_mjpeg_fragments(0x0100,0,UVC_FRAME_FORMAT_MJPEG,1280,720,1));

    reset_standard(size+32);
    size_t split=(size_t)size/2;
    start_frame(jpeg,split,UVC_STREAM_EOH);
    positive("standard first payload is held until EOF",published_count==0);
    start_frame(jpeg+split,size-split,UVC_STREAM_EOH|UVC_STREAM_EOF);
    positive("standard two payload headers removed with exact JPEG",exact(jpeg,size));
    start_frame(jpeg,size,UVC_STREAM_EOH|UVC_STREAM_EOF);
    positive("duplicate same FID after EOF never republishes",published_count==1);
    published_count=0;
    start_frame(jpeg,size,UVC_STREAM_EOH|UVC_STREAM_EOF|UVC_STREAM_FID);
    positive("next standard FID publishes exact following frame",exact(jpeg,size));

    reset_standard(size+32);
    start_frame(jpeg,1,UVC_STREAM_EOH);
    start_frame(jpeg+1,size-1,UVC_STREAM_EOH|UVC_STREAM_EOF);
    positive("standard SOI can span separate proper payloads",exact(jpeg,size));

    reset_standard(size+32);
    start_frame(jpeg,split,UVC_STREAM_EOH);
    start_frame(jpeg+split,size-split,UVC_STREAM_EOH|UVC_STREAM_ERR|UVC_STREAM_EOF);
    positive("standard ERR drops current entire frame",published_count==0);
    start_frame(jpeg,size,UVC_STREAM_EOH|UVC_STREAM_EOF|UVC_STREAM_FID);
    positive("next FID recovers after stream error",exact(jpeg,size));

    reset_standard(size+32);
    start_frame(jpeg,split,UVC_STREAM_EOH);
    uint8_t bad_header[]={2,UVC_STREAM_EOH|UVC_STREAM_PTS};
    _uvc_process_payload(&stream,bad_header,sizeof bad_header);
    start_frame(jpeg+split,size-split,UVC_STREAM_EOH|UVC_STREAM_EOF);
    positive("malformed optional PTS never publishes corrupted frame",published_count==0);
    start_frame(jpeg,size,UVC_STREAM_EOH|UVC_STREAM_EOF|UVC_STREAM_FID);
    positive("new FID recovers after malformed header",exact(jpeg,size));

    reset_standard(size+32);
    start_frame(jpeg,size-2,UVC_STREAM_EOH|UVC_STREAM_EOF);
    positive("standard EOF without JPEG EOI is rejected",published_count==0);
    start_frame(jpeg,size,UVC_STREAM_EOH|UVC_STREAM_EOF|UVC_STREAM_FID);
    positive("next FID recovers after truncated EOF",exact(jpeg,size));

    reset_standard(size+32);
    start_frame(jpeg,split,UVC_STREAM_EOH);
    start_frame(jpeg,size,UVC_STREAM_EOH|UVC_STREAM_EOF|UVC_STREAM_FID);
    positive("FID change discards old incomplete sample",exact(jpeg,size));

    reset_standard(size+32);
    uint8_t *timestamped=malloc(split+12);assert(timestamped);
    const uint8_t timestamps[]={12,UVC_STREAM_EOH|UVC_STREAM_PTS|UVC_STREAM_SCR,
        0x01,0x02,0x03,0xfe,0x04,0x05,0x06,0xff,0x01,0x00};
    memcpy(timestamped,timestamps,12);memcpy(timestamped+12,jpeg,split);
    _uvc_process_payload(&stream,timestamped,split+12);free(timestamped);
    positive("standard optional PTS/SCR read safely at full 32-bit range",
        stream.pts==UINT32_C(0xfe030201) && stream.last_scr==UINT32_C(0xff060504));
    start_frame(jpeg+split,size-split,UVC_STREAM_EOH|UVC_STREAM_EOF);
    positive("timestamp headers never enter standard JPEG",exact(jpeg,size));
    reset_standard(size+32);
    for (size_t pos=0;pos<(size_t)size;) {
        size_t len=(size_t)size-pos;
        if(len>16382)len=16382;
        uint8_t flags=UVC_STREAM_EOH;
        if(pos+len==(size_t)size)flags|=UVC_STREAM_EOF;
        start_frame(jpeg+pos,len,flags);pos+=len;
    }
    positive("standard negotiated 16KiB payloads each have their own header",exact(jpeg,size));

    reset_standard(size+32);
    start_frame(jpeg,split,UVC_STREAM_EOH);
    _uvc_standard_mjpeg_transfer_lost(&stream);
    start_frame(jpeg+split,size-split,UVC_STREAM_EOH|UVC_STREAM_EOF);
    positive("transport loss drops partial standard frame",published_count==0);
    start_frame(jpeg,size,UVC_STREAM_EOH|UVC_STREAM_EOF|UVC_STREAM_FID);
    positive("standard frame recovery after transport loss",exact(jpeg,size));

    reset_standard(size-2);
    start_frame(jpeg,size,UVC_STREAM_EOH|UVC_STREAM_EOF);
    positive("standard payload overflow never truncates and publishes",published_count==0 && stream.got_bytes==0);
    free(jpeg);free(buffer);free(published);free(meta);
    printf("SUMMARY failed=%d\n",failed);
    return failed?1:0;
}
