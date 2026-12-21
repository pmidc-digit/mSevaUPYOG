import React, { useEffect, useRef, useState } from "react";
import { ActionBar, SubmitBar } from "@mseva/digit-ui-react-components";
import { useTranslation } from "react-i18next";

const DigitCameraCapture = ({ onCapture, onCancel }) => {
  const videoRef = useRef(null);
  const canvasRef = useRef(null);
  const streamRef = useRef(null);   // ✅ IMPORTANT
  const {t} = useTranslation();

  const [stream, setStream] = useState(null);
  const [error, setError] = useState("");


  const stopCamera = () => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
  };

  /* ------------------ START CAMERA ------------------ */
  useEffect(() => {
    async function startCamera() {
      try {
        const mediaStream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: { ideal: "environment" } },
          audio: false
        });

        streamRef.current = mediaStream;
        videoRef.current.srcObject = mediaStream;
        setStream(mediaStream);
      } catch (err) {
        setError("Camera permission denied");
      }
    }

    startCamera();

    return () => {
      if (stream) {
        stopCamera();
        stream.getTracks().forEach((t) => t.stop());
      }
    };
  }, []);

  /* ------------------ CAPTURE IMAGE ------------------ */
  const capturePhoto = () => {
    const video = videoRef.current;
    if (!video?.videoWidth) return; // camera stream not ready yet

    const canvas = canvasRef.current;
    const ctx = canvas.getContext("2d");

    canvas.width = video.videoWidth;
    canvas.height = video.videoHeight;

    ctx.drawImage(video, 0, 0);

    /* --------- WATERMARK --------- */
    const timestamp = new Date().toLocaleString();

    ctx.fillStyle = "rgba(0,0,0,0.6)";
    ctx.fillRect(0, canvas.height - 50, canvas.width, 50);

    ctx.fillStyle = "#fff";
    ctx.font = "16px Arial";
    ctx.fillText(timestamp, 10, canvas.height - 20);

    /* --------- CONVERT TO FILE --------- */
    canvas.toBlob((blob) => {
      const file = new File([blob], `camera-capture-${Date.now()}.jpg`, {
        type: "image/jpeg"
      });

      stopCamera();

      onCapture(file, { timestamp });
    }, "image/jpeg", 0.9);
  };

  const handleCancel = () => {
    stopCamera();
    onCancel();
  };

  return (
    <div style={{ textAlign: "center" }}>
      <video
        ref={videoRef}
        autoPlay
        playsInline
        style={{
          width: "100%",
          borderRadius: "8px",
          background: "#000"
        }}
      />

      <canvas ref={canvasRef} style={{ display: "none" }} />

      {error && (
        <div style={{ color: "red", marginTop: "8px" }}>
          {t(error)}
        </div>
      )}

      {/* <button
        onClick={capturePhoto}
        style={{
          marginTop: "16px",
          padding: "12px 24px",
          fontSize: "16px",
          background: "#0B4B66",
          color: "#fff",
          border: "none",
          borderRadius: "6px"
        }}
      >
        Capture Photo
      </button> */}

      <div style={{display: "flex",justifyContent: "center",gap: "12px", marginTop: "16px"}}>
        {!error && <SubmitBar label={t("CAPTURE_IMAGE")} onSubmit={capturePhoto} />}
        <SubmitBar label={t("CANCEL")} onSubmit={handleCancel} />
      </div>
    </div>
  );
};

export default DigitCameraCapture;